package dev.marzahn.gloriana.logic.writing

import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.characters.DeleteResult
import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.connection.ConnectionDeleteResult
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.connection.HeldSecrets
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.contextlog.UsedLibrary
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyDeleteResult
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyHarness
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.keys.KeyFileResult
import dev.marzahn.gloriana.stubhost.PLAIN_REPLY
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class WritingImproverTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun sendsOnlyPromptAndDraftUnexpandedToChosenConnectionAndLogsIt() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat(fields = { it.copy(model = "chat-model") })
      val writingConnectionId = harness.connected(fields = { it.copy(model = "writing-model") })
      val prompt = "Polish for {{char}} and {{user}} without changing meaning."
      val draft = "helo {{user}} i ran fast"
      assertEquals(
        WritingSettingsSave.Saved,
        harness.writingSettings.save(
          WritingSettings(prompt = prompt, connection = ConnectionPick.Chosen(writingConnectionId)),
        ),
      )

      assertEquals(WritingStartResult.Started, harness.writingImprover.improve(chat.id, draft))

      val improved = withTimeout(5.seconds) {
        harness.writingImprover.improvements.first { it[chat.id] is LiveWritingImprovement.Improved }
          .getValue(chat.id)
      }
      assertEquals(LiveWritingImprovement.Improved(draft, PLAIN_REPLY), improved)

      val requests = harness.stub.recordedRequests()
      assertEquals(1, requests.size)
      val body = requests.single().getValue("body").jsonObject
      assertEquals("writing-model", body.getValue("model").jsonPrimitive.content)
      val messages = body.getValue("messages").jsonArray.map {
        it.jsonObject.getValue("role").jsonPrimitive.content to it.jsonObject.getValue("content").jsonPrimitive.content
      }
      assertEquals(listOf("system" to prompt, "user" to draft), messages)

      val summaries = harness.library.contextLogs.logs(chat.id).first()
      assertEquals(1, summaries.size)
      assertEquals(RequestKind.ImproveWriting, summaries.single().kind)
      assertEquals(draft, summaries.single().latestMessage)
      val log = assertNotNull(harness.library.contextLogs.log(summaries.single().id).first())
      assertEquals(UsedLibrary(preset = null, lorebooks = emptyList(), regexScripts = emptyList()), log.used)
      assertEquals(
        listOf(LogOrigin.WritingPrompt to prompt, LogOrigin.WritingDraft to draft),
        log.sections.map { it.origin to it.text },
      )
    }
  }

  @Test
  fun usesCurrentChatConnectionAndRefusesWhenChatHasNone() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat(fields = { it.copy(model = "chat-model") })
      val connectionId = assertNotNull(chat.connectionId)

      assertEquals(WritingStartResult.Started, harness.writingImprover.improve(chat.id, "quick draft"))
      val improved = withTimeout(5.seconds) {
        harness.writingImprover.improvements.first { it[chat.id] is LiveWritingImprovement.Improved }
          .getValue(chat.id)
      }
      assertEquals(LiveWritingImprovement.Improved("quick draft", PLAIN_REPLY), improved)
      assertEquals(
        "chat-model",
        harness.stub.recordedRequests().single().getValue("body").jsonObject.getValue("model").jsonPrimitive.content,
      )

      assertEquals(ConnectionDeleteResult.Deleted, harness.library.connections.repository.delete(connectionId))
      assertEquals(WritingStartResult.NoConnection, harness.writingImprover.improve(chat.id, "another draft"))
    }
  }

  @Test
  fun aKeyThatCannotBeOpenedRefusesTheImprovementAndLogsNothing() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat()
      val erased = harness.library.connections.vault.erase(assertNotNull(chat.connectionId))
      assertEquals(KeyFileResult.Done, erased)

      val refused = assertIs<WritingStartResult.KeysNotReady>(harness.writingImprover.improve(chat.id, "quick draft"))

      assertEquals(ModelApiError.KeysMissing(HeldSecrets.Key), refused.error)
      assertEquals(emptyList(), harness.library.contextLogs.logs(chat.id).first())
    }
  }

  @Test
  fun rejectsWhitespaceOnlyDraft() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat()

      assertEquals(WritingStartResult.NothingToImprove, harness.writingImprover.improve(chat.id, ""))
      assertEquals(WritingStartResult.NothingToImprove, harness.writingImprover.improve(chat.id, "   \n\t "))
      assertEquals(emptyList(), harness.stub.recordedRequests())
    }
  }

  @Test
  fun stopDiscardsArrivedTextAndLeavesOriginalDraftToRestore() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat()
      val draft = "my original draft"
      harness.gate.close(textsLetThrough = 1)

      assertEquals(WritingStartResult.Started, harness.writingImprover.improve(chat.id, draft))
      val writing = withTimeout(5.seconds) {
        harness.writingImprover.improvements.first {
          val state = it[chat.id]
          state is LiveWritingImprovement.Writing && state.arrived.isNotEmpty()
        }.getValue(chat.id)
      }
      assertIs<LiveWritingImprovement.Writing>(writing)
      assertEquals(draft, writing.originalDraft)
      assertTrue(PLAIN_REPLY.startsWith(writing.arrived))

      harness.writingImprover.stop(chat.id)
      val stopped = withTimeout(5.seconds) {
        harness.writingImprover.improvements.first { it[chat.id] is LiveWritingImprovement.Stopped }
          .getValue(chat.id)
      }
      assertEquals(LiveWritingImprovement.Stopped(draft), stopped)
      harness.writingImprover.dismiss(chat.id)
      assertNull(harness.writingImprover.improvements.first()[chat.id])
    }
  }

  @Test
  fun hostFailureMarksContextLogFailedAndLeavesOriginalDraftToRestore() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat("500")
      val draft = "draft kept on failure"

      assertEquals(WritingStartResult.Started, harness.writingImprover.improve(chat.id, draft))
      val failed = withTimeout(5.seconds) {
        harness.writingImprover.improvements.first { it[chat.id] is LiveWritingImprovement.Failed }
          .getValue(chat.id)
      }
      assertIs<LiveWritingImprovement.Failed>(failed)
      assertEquals(draft, failed.originalDraft)
      val host = assertIs<ReplyFailure.Host>(failed.failure)
      assertIs<ModelApiError.HostError>(host.error)

      val log = harness.library.contextLogs.logs(chat.id).first().single()
      assertEquals(RequestKind.ImproveWriting, log.kind)
      assertEquals(RequestFailure.HostError, log.failure)
      assertEquals(log.id, failed.logId)
    }
  }

  @Test
  fun aStreamThatEndsEarlyFailsAsTheHostsAndNotAsGlorianas() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat("cut-off")

      assertEquals(WritingStartResult.Started, harness.writingImprover.improve(chat.id, "draft kept"))
      val ended = withTimeout(5.seconds) {
        harness.writingImprover.improvements.first { it[chat.id] is LiveWritingImprovement.Failed }
          .getValue(chat.id)
      }

      assertEquals(ReplyFailure.EndedEarly, assertIs<LiveWritingImprovement.Failed>(ended).failure)
      assertEquals(RequestFailure.EndedEarly, harness.library.contextLogs.logs(chat.id).first().single().failure)
    }
  }

  @Test
  fun aReplyCutOffAtItsTokenLimitFailsAndLeavesTheDraftToRestore() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat("length")

      assertEquals(WritingStartResult.Started, harness.writingImprover.improve(chat.id, "draft kept"))
      val ended = withTimeout(5.seconds) {
        harness.writingImprover.improvements.first { it[chat.id] is LiveWritingImprovement.Failed }
          .getValue(chat.id)
      }

      val failed = assertIs<LiveWritingImprovement.Failed>(ended)
      assertEquals(ReplyFailure.WritingTooLong, failed.failure)
      assertEquals("draft kept", failed.originalDraft)
      assertEquals(RequestFailure.WritingTooLong, harness.library.contextLogs.logs(chat.id).first().single().failure)
    }
  }

  @Test
  fun oneGenerationPerChatBlocksOverlapWithRepliesAndImpersonation() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat()
      harness.gate.close()

      assertEquals(WritingStartResult.Started, harness.writingImprover.improve(chat.id, "draft one"))
      withTimeout(5.seconds) {
        harness.writingImprover.improvements.first { it[chat.id] is LiveWritingImprovement.Writing }
      }

      assertEquals(WritingStartResult.GenerationRunning, harness.writingImprover.improve(chat.id, "draft two"))
      assertEquals(ReplyStartResult.ReplyRunning, harness.writer.send(chat.id, "hello"))
      assertEquals(ReplyStartResult.ReplyRunning, harness.impersonations.impersonate(chat.id))

      harness.writingImprover.stop(chat.id)
      withTimeout(5.seconds) {
        harness.writingImprover.improvements.first { it[chat.id] is LiveWritingImprovement.Stopped }
      }

      assertIs<ReplyStartResult.Started>(harness.writer.send(chat.id, "hello"))
      withTimeout(5.seconds) {
        harness.writer.replies.first { it[chat.id] is LiveReply.Writing }
      }
      assertEquals(WritingStartResult.GenerationRunning, harness.writingImprover.improve(chat.id, "draft three"))

      harness.gate.open()
      harness.writer.stop(chat.id)
      withTimeout(5.seconds) {
        harness.writer.replies.first { it[chat.id] is LiveReply.Unfinished }
      }
    }
  }

  @Test
  fun deletingChatOrCharacterClearsSettledImprovement() = runBlocking {
    ReplyHarness(directory).use { harness ->
      val chat = harness.chat()
      assertEquals(WritingStartResult.Started, harness.writingImprover.improve(chat.id, "draft to forget"))
      withTimeout(5.seconds) {
        harness.writingImprover.improvements.first { it[chat.id] is LiveWritingImprovement.Improved }
      }

      assertEquals(ReplyDeleteResult.Done(ChatDeleteResult.Deleted), harness.writer.delete(chat.id))
      assertNull(harness.writingImprover.improvements.first()[chat.id])

      val chatWithCharacter = harness.chat()
      assertEquals(
        WritingStartResult.Started,
        harness.writingImprover.improve(chatWithCharacter.id, "character draft to forget"),
      )
      withTimeout(5.seconds) {
        harness.writingImprover.improvements.first { it[chatWithCharacter.id] is LiveWritingImprovement.Improved }
      }

      assertEquals(
        DeleteResult.Deleted,
        harness.characterDeletes().delete(chatWithCharacter.characterIds.single(), ChatsOfDeletedCharacter.Delete),
      )
      assertNull(harness.writingImprover.improvements.first()[chatWithCharacter.id])
    }
  }
}
