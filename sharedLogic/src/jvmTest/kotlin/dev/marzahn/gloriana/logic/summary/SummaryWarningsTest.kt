package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.SettingChange
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.nio.file.Files
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.test.Test
import kotlin.test.assertEquals

class SummaryWarningsTest {
  private fun connection() = Connection(
    id = UuidV7IdFactory.newId(),
    fields = ConnectionFields("Main", ApiFormat.OpenAiChatCompletions, "https://example.test", "gpt-4o"),
    key = null,
    headers = emptyList(),
  )

  @OptIn(ExperimentalPathApi::class)
  private fun withWarnings(block: suspend (LibrarySettings, SummaryWarnings) -> Unit) = runBlocking {
    val directory = Files.createTempDirectory("summary-warnings")
    val db = guardedGlorianaDatabase(directory)
    try {
      val settings = LibrarySettings(db, UpdatedAtClock())
      val warnings = SummaryWarnings(db, settings, ProblemLog { _, _ -> })
      block(settings, warnings)
    } finally {
      db.close()
      directory.deleteRecursively()
    }
  }

  @Test
  fun hostAndUnexpectedFailuresRestoreAsRestored() = withWarnings { _, warnings ->
    val hostChat = UuidV7IdFactory.newId()
    val failedChat = UuidV7IdFactory.newId()

    val unreachable = ReplyFailure.Host(ModelApiError.Unreachable)
    warnings.markFailed(hostChat, SummaryFailure.RequestFailed(unreachable, connection(), UuidV7IdFactory.newId()))
    warnings.markFailed(failedChat, SummaryFailure.Failed)

    val restored = warnings.observe().first()
    assertEquals(SummaryFailure.Restored, restored[hostChat])
    assertEquals(SummaryFailure.Restored, restored[failedChat])
  }

  @Test
  fun noConnectionAndInterruptedKeepTheirKindAcrossRestore() = withWarnings { _, warnings ->
    val noConnChat = UuidV7IdFactory.newId()
    val interruptedChat = UuidV7IdFactory.newId()

    warnings.markFailed(noConnChat, SummaryFailure.NoConnection)
    warnings.markInFlight(interruptedChat)

    val restored = warnings.observe().first()
    assertEquals(SummaryFailure.NoConnection, restored[noConnChat])
    assertEquals(SummaryFailure.Interrupted, restored[interruptedChat])
  }

  @Test
  fun legacyPersistedWarningValuesRestoreAsRestored() = withWarnings { settings, warnings ->
    val legacyJsonNames = listOf(
      "ConnectionUnreadable",
      "BackgroundTimeRanOut",
      "Refused",
      "StorageFull",
      "Failed",
    )
    val ids = legacyJsonNames.map { UuidV7IdFactory.newId() }
    val rawJson = ids.zip(legacyJsonNames).joinToString(prefix = "{", postfix = "}") { (id, name) ->
      """"$id":"$name""""
    }
    val decoded = Json.decodeFromString(SummaryWarningsSetting.serializer, rawJson)
    settings.update(SummaryWarningsSetting) { SettingChange.Write(decoded, Unit) }

    val restored = warnings.observe().first()
    ids.forEach { chatId ->
      assertEquals(SummaryFailure.Restored, restored[chatId])
    }
  }
}
