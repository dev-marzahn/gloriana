package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.connection.ConnectionDeleteResult
import dev.marzahn.gloriana.logic.connection.ConnectionLibrary
import dev.marzahn.gloriana.logic.connection.draft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class SummarySettingsTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun defaultsMatchTheOwnersChoices() = runTest {
    ConnectionLibrary(directory).use { library ->
      val expected = SummarySettings(
        verbatimMessages = 30,
        verbatimTokens = null,
        snippetMessages = 3,
        layerSize = 5,
        promoted = 3,
        layers = 3,
        summaryPrompt = SummarySettings.DEFAULT_SUMMARY_PROMPT,
        summaryConnection = ConnectionPick.CurrentChat,
      )

      assertEquals(expected, library.summarySettings.current())
      assertEquals(expected, library.summarySettings.observe().first())
    }
  }

  @Test
  fun everySettingReadsBackAsWritten() = runTest {
    ConnectionLibrary(directory).use { library ->
      val connection = library.created(draft(name = "Summariser"))
      val updated = SummarySettings(
        verbatimMessages = 20,
        verbatimTokens = 4_000,
        snippetMessages = 4,
        layerSize = 8,
        promoted = 4,
        layers = 4,
        summaryPrompt = "Write a concise scene summary.",
        summaryConnection = ConnectionPick.Chosen(connection.id),
      )

      assertEquals(SummarySettingsSave.Saved, library.summarySettings.save(updated))
      assertEquals(updated, library.summarySettings.current())
      assertEquals(updated, library.summarySettings.observe().first())

      val cleared = updated.copy(verbatimTokens = null, summaryConnection = ConnectionPick.CurrentChat)
      assertEquals(SummarySettingsSave.Saved, library.summarySettings.save(cleared))
      assertEquals(cleared, library.summarySettings.current())
    }
  }

  @Test
  fun outOfRangeSettingsAreRefusedWithoutChangingStoredValues() = runTest {
    ConnectionLibrary(directory).use { library ->
      val below = SummarySettings(
        verbatimMessages = 1,
        verbatimTokens = 499,
        snippetMessages = 0,
        layerSize = 1,
        promoted = 1,
        layers = 0,
        summaryPrompt = "   ",
      )
      val above = SummarySettings(
        verbatimMessages = 1_001,
        verbatimTokens = 1_000_001,
        snippetMessages = 51,
        layerSize = 51,
        promoted = 52,
        layers = 11,
      )

      val expectedBelow = setOf(
        SummarySettingsProblem.VerbatimMessages,
        SummarySettingsProblem.VerbatimTokens,
        SummarySettingsProblem.SnippetMessages,
        SummarySettingsProblem.LayerSize,
        SummarySettingsProblem.Promoted,
        SummarySettingsProblem.Layers,
        SummarySettingsProblem.SummaryPrompt,
      )
      assertEquals(SummarySettingsSave.Refused(expectedBelow), library.summarySettings.save(below))
      assertEquals(
        SummarySettingsSave.Refused(expectedBelow - SummarySettingsProblem.SummaryPrompt),
        library.summarySettings.save(above),
      )
      assertEquals(SummarySettings(), library.summarySettings.current())
    }
  }

  @Test
  fun savingAMissingChosenConnectionIsRefusedWithoutChangingStoredValues() = runTest {
    ConnectionLibrary(directory).use { library ->
      val result = library.summarySettings.save(
        SummarySettings(summaryConnection = ConnectionPick.Chosen(Uuid.random())),
      )

      assertEquals(
        SummarySettingsSave.Refused(setOf(SummarySettingsProblem.SummaryConnectionMissing)),
        result,
      )
      assertEquals(SummarySettings(), library.summarySettings.current())
    }
  }

  @Test
  fun deletingSummarisationConnectionMovesItToTheDefaultAndThenToCurrentChat() = runTest {
    ConnectionLibrary(directory).use { library ->
      val first = library.created(draft(name = "First"))
      val second = library.created(draft(name = "Second"))
      library.created(draft(name = "Third"))

      assertEquals(first.id, library.default())
      assertEquals(
        SummarySettingsSave.Saved,
        library.summarySettings.save(SummarySettings(summaryConnection = ConnectionPick.Chosen(second.id))),
      )

      assertEquals(ConnectionDeleteResult.Deleted, library.repository.delete(second.id))
      assertEquals(
        ConnectionPick.Chosen(first.id),
        library.summarySettings.current().summaryConnection,
      )

      assertEquals(ConnectionDeleteResult.Deleted, library.repository.delete(first.id))
      assertEquals(
        ConnectionPick.CurrentChat,
        library.summarySettings.current().summaryConnection,
      )
    }
  }

  @Test
  fun deletingAConnectionLeavesCurrentChatAndOtherChosenConnectionsUntouched() = runTest {
    ConnectionLibrary(directory).use { library ->
      val first = library.created(draft(name = "First"))
      val second = library.created(draft(name = "Second"))

      assertEquals(ConnectionDeleteResult.Deleted, library.repository.delete(first.id))
      assertEquals(ConnectionPick.CurrentChat, library.summarySettings.current().summaryConnection)

      val third = library.created(draft(name = "Third"))
      assertEquals(
        SummarySettingsSave.Saved,
        library.summarySettings.save(SummarySettings(summaryConnection = ConnectionPick.Chosen(third.id))),
      )

      assertEquals(ConnectionDeleteResult.Deleted, library.repository.delete(second.id))
      assertEquals(ConnectionPick.Chosen(third.id), library.summarySettings.current().summaryConnection)
    }
  }

  @Test
  fun movingChatsOffADeletedConnectionDoesNotRewriteSummaryConnection() = runTest {
    ConnectionLibrary(directory).use { library ->
      val first = library.created(draft(name = "First"))
      val second = library.created(draft(name = "Second"))

      assertEquals(
        SummarySettingsSave.Saved,
        library.summarySettings.save(SummarySettings(summaryConnection = ConnectionPick.Chosen(second.id))),
      )

      assertEquals(first.id, library.default.moveChatsOffDeleted(second.id))
      assertEquals(
        ConnectionPick.Chosen(second.id),
        library.summarySettings.current().summaryConnection,
      )
    }
  }
}
