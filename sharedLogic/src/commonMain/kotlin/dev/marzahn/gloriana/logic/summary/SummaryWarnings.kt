package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.settings.LibrarySetting
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.SettingChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.uuid.Uuid

@Serializable
internal enum class PersistedSummaryWarning {
  NoConnection,
  ConnectionUnreadable,
  BackgroundTimeRanOut,
  Interrupted,
  Refused,
  StorageFull,
  Failed,
}

internal val SummaryWarningsSetting = LibrarySetting(
  "summaryWarnings",
  MapSerializer(String.serializer(), PersistedSummaryWarning.serializer()),
)

internal class SummaryWarnings(private val settings: LibrarySettings, private val problems: ProblemLog) {
  fun observe(): Flow<Map<Uuid, SummaryFailure>> = settings.observe(SummaryWarningsSetting)
    .map { raw ->
      raw.orEmpty().entries.mapNotNull { (key, value) ->
        parseUuid(key)?.let { it to value.toFailure() }
      }.toMap()
    }
    .distinctUntilChanged()

  suspend fun markInFlight(chatId: Uuid) = update(chatId, PersistedSummaryWarning.Interrupted)

  suspend fun markFailed(chatId: Uuid, failure: SummaryFailure) = update(chatId, failure.persisted())

  suspend fun clear(chatId: Uuid) = update(chatId, null)

  private suspend fun update(chatId: Uuid, warning: PersistedSummaryWarning?) {
    failingAs({ problems.record("Summary warning could not be updated", it) }) {
      val key = chatId.toString()
      settings.update(SummaryWarningsSetting) { current ->
        val map = current.orEmpty()
        val next = if (warning == null) map - key else map + (key to warning)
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

private fun SummaryFailure.persisted(): PersistedSummaryWarning = when (this) {
  SummaryFailure.NoConnection -> PersistedSummaryWarning.NoConnection
  SummaryFailure.ConnectionUnreadable -> PersistedSummaryWarning.ConnectionUnreadable
  SummaryFailure.BackgroundTimeRanOut -> PersistedSummaryWarning.BackgroundTimeRanOut
  SummaryFailure.Interrupted -> PersistedSummaryWarning.Interrupted
  SummaryFailure.Refused -> PersistedSummaryWarning.Refused
  SummaryFailure.StorageFull -> PersistedSummaryWarning.StorageFull
  SummaryFailure.Failed, is SummaryFailure.Host -> PersistedSummaryWarning.Failed
}

private fun PersistedSummaryWarning.toFailure(): SummaryFailure = when (this) {
  PersistedSummaryWarning.NoConnection -> SummaryFailure.NoConnection
  PersistedSummaryWarning.ConnectionUnreadable -> SummaryFailure.ConnectionUnreadable
  PersistedSummaryWarning.BackgroundTimeRanOut -> SummaryFailure.BackgroundTimeRanOut
  PersistedSummaryWarning.Interrupted -> SummaryFailure.Interrupted
  PersistedSummaryWarning.Refused -> SummaryFailure.Refused
  PersistedSummaryWarning.StorageFull -> SummaryFailure.StorageFull
  PersistedSummaryWarning.Failed -> SummaryFailure.Failed
}
