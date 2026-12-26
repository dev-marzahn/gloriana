package dev.marzahn.gloriana.logic.summary

import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.RecallResult
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.generation.ReplyHarness
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.storage.LIBRARY_SETTINGS_TABLE
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private val CUT_AFTER_TWO_MESSAGES = SummarySettings(verbatimMessages = 2, snippetMessages = 1)

class OutdatedSummaryWarningTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aSavedSnippetLeavesNoFailureWhileTheStoredWarningStillSaysInterrupted() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chatWithOneCutDue("normal")
      harness.library.database.refuseToClearSummaryWarnings()

      harness.summaryScheduler.onMessageSaved(chat.id)
      harness.awaitSummaryEnd(chat.id)

      val stored = SummaryWarnings(
        harness.library.database,
        LibrarySettings(harness.library.database, UpdatedAtClock()),
        ProblemLog { _, _ -> },
      )
      assertEquals(1, harness.snippets.summary(chat.id).size)
      assertEquals(SummaryFailure.Interrupted, stored.observe().first()[chat.id])
      assertNull(harness.summaryScheduler.observeFailure(chat.id).first())
    }
  }

  @Test
  fun aRunWhoseMessagesWereRecalledLeavesNoWarningAfterARestart() = runBlocking {
    val chat = ReplyHarness(directory).use { harness ->
      harness.chatWithOneCutDue("normal").also { harness.recallDuringSummary(it.id) }
    }

    assertNull(failureAfterRestart(chat.id))
  }

  @Test
  fun aRunWhoseMessagesWereRecalledKeepsTheFailureFromBeforeIt() = runBlocking {
    val chat = ReplyHarness(directory).use { harness ->
      harness.chatWithOneCutDue("http-500").also {
        harness.summaryScheduler.onMessageSaved(it.id)
        harness.awaitSummaryEnd(it.id)
      }
    }

    ReplyHarness(directory).use { harness ->
      val working = ConnectionPick.Chosen(harness.connected("normal"))
      harness.summarySettings.save(CUT_AFTER_TWO_MESSAGES.copy(summaryConnection = working))
      harness.recallDuringSummary(chat.id)
      assertEquals(SummaryFailure.Restored, harness.summaryScheduler.observeFailure(chat.id).first())
    }

    assertEquals(SummaryFailure.Restored, failureAfterRestart(chat.id))
  }

  @Test
  fun aRunWhoseMessagesWereRecalledKeepsAStoppedChatStopped() = runBlocking {
    val chat = ReplyHarness(directory).use { harness ->
      harness.chatWithOneCutDue("length").also {
        harness.summaryScheduler.onMessageSaved(it.id)
        harness.awaitSummaryEnd(it.id)
        val stop = assertIs<SummaryFailure.CutOff>(harness.summaryScheduler.observeFailure(it.id).first())

        val working = ConnectionPick.Chosen(harness.connected("normal"))
        harness.summarySettings.save(CUT_AFTER_TWO_MESSAGES.copy(summaryConnection = working))
        harness.recallDuringSummary(it.id)

        assertEquals(stop, harness.summaryScheduler.observeFailure(it.id).first())
      }
    }

    assertIs<SummaryFailure.CutOff>(failureAfterRestart(chat.id))
    Unit
  }

  private suspend fun failureAfterRestart(chatId: Uuid): SummaryFailure? =
    ReplyHarness(directory).use { it.summaryScheduler.observeFailure(chatId).first() }
}

private suspend fun ReplyHarness.chatWithOneCutDue(mode: String): Chat {
  val chat = chat(mode)
  summarySettings.save(CUT_AFTER_TWO_MESSAGES)
  for (position in 1L..2L) insertMessage(chat.id, position, "Turn $position")
  return chat
}

private suspend fun ReplyHarness.recallDuringSummary(chatId: Uuid) {
  val firstMessage = library.repository.messages(chatId).first().first()
  gate.close()
  summaryScheduler.onMessageSaved(chatId)
  assertIs<RecallResult.Recalled>(library.messageActions.recall(chatId, firstMessage.id))
  gate.open()
  awaitSummaryEnd(chatId)
  assertEquals(emptyList(), snippets.summary(chatId))
}

private suspend fun ReplyHarness.awaitSummaryEnd(chatId: Uuid) = withTimeout(15.seconds) {
  summaryScheduler.observeRunning(chatId).first { !it }
}

private suspend fun GlorianaDatabase.refuseToClearSummaryWarnings() = useWriterConnection { connection ->
  listOf("INSERT", "UPDATE").forEach { change ->
    connection.execSQL(
      "CREATE TRIGGER refuse_clearing_$change BEFORE $change ON $LIBRARY_SETTINGS_TABLE " +
        "WHEN NEW.`key` = '${SummaryWarningsSetting.key}' AND NEW.value IS NULL " +
        "BEGIN SELECT RAISE(ABORT, 'refused'); END",
    )
  }
}
