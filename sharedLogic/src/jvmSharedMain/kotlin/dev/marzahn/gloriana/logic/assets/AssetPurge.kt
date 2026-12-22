package dev.marzahn.gloriana.logic.assets

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.debug.DebugSwitch
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlinx.coroutines.launch
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import kotlin.time.Duration.Companion.hours

private val UNUSED_FOR = 24.hours
private val PURGE_EVERY = 24.hours
private const val LAST_PURGE_FILE = "last-purge"
private val KEPT_COPIES = listOf("pre-migration", "pre-restore.db")

internal enum class PurgeRule {
  Scheduled,
  Now,
  ;

  fun isEligible(modifiedAt: Long, now: Long): Boolean = when (this) {
    Now -> true
    Scheduled -> now - modifiedAt >= UNUSED_FOR.inWholeMilliseconds
  }
}

internal sealed interface PurgeOutcome {
  data class Completed(val removedAssets: Int) : PurgeOutcome

  data object SkippedImportInProgress : PurgeOutcome

  data object SkippedKeptBackup : PurgeOutcome
}

internal class AssetPurge(
  private val store: AssetStore,
  private val library: LibraryDirectory,
  private val references: List<AssetReferences>,
  private val lock: AssetWriteLock,
  private val clock: UpdatedAtClock,
) {
  suspend fun run(rule: PurgeRule): PurgeOutcome = lock.unlessImporting {
    if (KEPT_COPIES.any { Files.exists(library.path().resolve(it)) }) {
      return@unlessImporting PurgeOutcome.SkippedKeptBackup
    }
    val now = clock.now()
    val referenced = references.flatMapTo(mutableSetOf()) { it.referencedHashes() }
    store.stagingFiles().filter { PurgeRule.Scheduled.isEligible(it.modifiedAt, now) }
      .forEach { storeIo { Files.deleteIfExists(it.file) } }
    val unused = store.storedFiles().filter { it.hash !in referenced && rule.isEligible(it.modifiedAt, now) }
    unused.forEach { store.delete(it.hash) }
    storeIo { Files.write(library.path().resolve(LAST_PURGE_FILE), now.toString().toByteArray()) }
    PurgeOutcome.Completed(unused.size)
  } ?: PurgeOutcome.SkippedImportInProgress

  fun isDue(): Boolean {
    val lastRun = fallingBackTo(null, ::readLastRun)
    return lastRun == null || clock.now() - lastRun >= PURGE_EVERY.inWholeMilliseconds
  }

  private fun readLastRun(): Long? = try {
    String(Files.readAllBytes(library.path().resolve(LAST_PURGE_FILE))).trim().toLongOrNull()
  } catch (_: NoSuchFileException) {
    null
  }
}

enum class AssetSwitch(override val key: String) : DebugSwitch {
  PurgeNow("assets.purge.now"),
}

internal class AssetPurgeAtStart(
  purge: AssetPurge,
  switches: DebugSwitches,
  scope: ApplicationScope,
  problemLog: ProblemLog,
) {
  init {
    purgeRuleAtStart(switches, purge::isDue)?.let { rule ->
      scope.launch {
        failingAs({ error -> problemLog.record("asset purge failed", error) }) { purge.run(rule) }
      }
    }
  }
}

internal fun purgeRuleAtStart(switches: DebugSwitches, isDue: () -> Boolean): PurgeRule? = when {
  switches.isOn(AssetSwitch.PurgeNow) -> PurgeRule.Now
  isDue() -> PurgeRule.Scheduled
  else -> null
}
