package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.settings.LibrarySetting
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.SettingChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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

internal class SummaryWarnings(private val settings: LibrarySettings, private val problems: ProblemLog) {
  fun observe(): Flow<Map<Uuid, SummaryFailure>> = settings.observe(SummaryWarningsSetting)
    .map { raw ->
      raw.orEmpty().entries.mapNotNull { (key, value) ->
        parseUuid(key)?.let { it to value.toFailure() }
      }.toMap()
    }
    .distinctUntilChanged()

  suspend fun find(chatId: Uuid): SummaryFailure? = failingAs({ cause ->
    problems.record("Summary warning could not be read", cause)
    null
  }) { settings.read(SummaryWarningsSetting)?.get(chatId.toString())?.toFailure() }

  suspend fun markInFlight(chatId: Uuid) = update(chatId, WrittenSummaryWarning.Interrupted)

  suspend fun markFailed(chatId: Uuid, failure: SummaryFailure) = update(chatId, failure.persisted())

  suspend fun clear(chatId: Uuid) = update(chatId, null)

  private suspend fun update(chatId: Uuid, warning: WrittenSummaryWarning?) {
    failingAs({ problems.record("Summary warning could not be updated", it) }) {
      val key = chatId.toString()
      settings.update(SummaryWarningsSetting) { current ->
        val map = current.orEmpty()
        val next = if (warning == null) map - key else map + (key to warning.persisted)
        if (next == map) {
          SettingChange.Keep(Unit)
        } else {
          SettingChange.Write(next.takeIf { it.isNotEmpty() }, Unit)
        }
      }
    }
  }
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
