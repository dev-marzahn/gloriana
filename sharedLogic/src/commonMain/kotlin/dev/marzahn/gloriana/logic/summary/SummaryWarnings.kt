package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.settings.LibrarySetting
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.SettingChange
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.serializer
import kotlin.uuid.Uuid

private enum class WrittenSummaryWarning(val persisted: PersistedSummaryWarning) {
  NoConnection(PersistedSummaryWarning.NoConnection),
  Interrupted(PersistedSummaryWarning.Interrupted),
  Failed(PersistedSummaryWarning.Failed),
}

@Serializable
internal enum class PersistedSummaryWarning {
  NoConnection,
  Interrupted,
  Failed,
  @SerialName("ConnectionUnreadable")
  LegacyConnectionUnreadable,
  @SerialName("BackgroundTimeRanOut")
  LegacyBackgroundTimeRanOut,
  @SerialName("Refused")
  LegacyRefused,
  @SerialName("StorageFull")
  LegacyStorageFull,
}

internal val SummaryWarningsSetting = LibrarySetting(
  "summaryWarnings",
  MapSerializer(String.serializer(), serializer<PersistedSummaryWarning>()),
)

private val SummaryStopsSetting = LibrarySetting(
  "summaryStops",
  MapSerializer(String.serializer(), serializer<SummarySetupFingerprint>()),
)

internal class SummaryWarnings(
  private val database: GlorianaDatabase,
  private val settings: LibrarySettings,
  private val problems: ProblemLog,
) {
  fun observe(): Flow<Map<Uuid, SummaryFailure>> =
    combine(settings.observe(SummaryWarningsSetting), settings.observe(SummaryStopsSetting)) { warnings, stops ->
      warnings.orEmpty().entries.mapNotNull { (key, warning) ->
        parseUuid(key)?.let { it to (stops?.get(key)?.let(SummaryFailure::CutOff) ?: warning.toFailure()) }
      }.toMap()
    }.distinctUntilChanged()

  suspend fun find(chatId: Uuid): SummaryFailure? = failingAs({ cause ->
    problems.record("Summary warning could not be read", cause)
    null
  }) { observe().first()[chatId] }

  suspend fun markInFlight(chatId: Uuid) = update(chatId, WrittenSummaryWarning.Interrupted, stoppedBy = null)

  suspend fun markFailed(chatId: Uuid, failure: SummaryFailure) =
    update(chatId, failure.persisted(), stoppedBy = (failure as? SummaryFailure.CutOff)?.setup)

  suspend fun clear(chatId: Uuid) = update(chatId, warning = null, stoppedBy = null)

  private suspend fun update(chatId: Uuid, warning: WrittenSummaryWarning?, stoppedBy: SummarySetupFingerprint?) {
    failingAs({ problems.record("Summary warning could not be updated", it) }) {
      database.writeTransaction {
        settings.setForChat(SummaryWarningsSetting, chatId, warning?.persisted)
        settings.setForChat(SummaryStopsSetting, chatId, stoppedBy)
      }
    }
  }
}

private suspend fun <T : Any> LibrarySettings.setForChat(
  setting: LibrarySetting<Map<String, T>>,
  chatId: Uuid,
  value: T?,
) = update(setting) { current ->
  val key = chatId.toString()
  val before = current.orEmpty()
  val after = if (value == null) before - key else before + (key to value)
  if (after == before) SettingChange.Keep(Unit) else SettingChange.Write(after.takeIf { it.isNotEmpty() }, Unit)
}

private fun parseUuid(raw: String): Uuid? = try {
  Uuid.parse(raw)
} catch (_: IllegalArgumentException) {
  null
}

private fun SummaryFailure.persisted(): WrittenSummaryWarning = when (this) {
  SummaryFailure.NoConnection -> WrittenSummaryWarning.NoConnection
  SummaryFailure.Interrupted -> WrittenSummaryWarning.Interrupted
  SummaryFailure.ConnectionUnreadable,
  SummaryFailure.BackgroundTimeRanOut,
  SummaryFailure.StorageFull,
  SummaryFailure.Failed,
  is SummaryFailure.CutOff,
  is SummaryFailure.RequestFailed,
  SummaryFailure.Restored,
  -> WrittenSummaryWarning.Failed
}

private fun PersistedSummaryWarning.toFailure(): SummaryFailure = when (this) {
  PersistedSummaryWarning.NoConnection -> SummaryFailure.NoConnection
  PersistedSummaryWarning.Interrupted -> SummaryFailure.Interrupted
  PersistedSummaryWarning.Failed,
  PersistedSummaryWarning.LegacyConnectionUnreadable,
  PersistedSummaryWarning.LegacyBackgroundTimeRanOut,
  PersistedSummaryWarning.LegacyRefused,
  PersistedSummaryWarning.LegacyStorageFull,
  -> SummaryFailure.Restored
}
