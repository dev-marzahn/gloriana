package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.RecallResult
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.HeldSecrets
import dev.marzahn.gloriana.logic.connection.MASK
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.TEST_KEY
import dev.marzahn.gloriana.logic.keys.KeyFileResult
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class SharedFailure(
  val name: String,
  val expected: KClass<out ModelApiError>,
  val chat: suspend ReplyHarness.() -> Chat,
)

class ReplyFailureTest {
  @TempDir
  lateinit var directory: Path

  private val harness by lazy { ReplyHarness(directory) }

  @AfterEach
  fun close() = harness.close()

  private val sharedFailures = listOf(
    SharedFailure("key rejected", ModelApiError.KeyRejected::class) { chat("401") },
    SharedFailure("key forbidden", ModelApiError.KeyRejected::class) { chat("403") },
    SharedFailure("rate limited", ModelApiError.RateLimited::class) { chat("429") },
    SharedFailure("host error", ModelApiError.HostError::class) { chat("500") },
    SharedFailure("broken stream", ModelApiError.HostError::class) { chat("stream-error") },
    SharedFailure("unreachable", ModelApiError.Unreachable::class) {
      chat { it.copy(baseUrl = "http://127.0.0.1:9/v1") }
    },
    SharedFailure("timeout", ModelApiError.Timeout::class) { chatThatTimesOut() },
  )

  private suspend fun failedWith(chat: Chat): ModelApiError {
    val messageId = harness.sent(chat.id)
    val live = assertIs<LiveReply.Failed>(harness.settled(chat.id))
    assertEquals(messageId, live.messageId)
    return assertIs<ReplyFailure.Host>(live.failure).error
  }

  @Test
  fun eachSharedFailureKeepsTheSentMessageAndShowsItsError() = runBlocking {
    sharedFailures.forEach { failure ->
      val chat = failure.chat(harness)

      val error = failedWith(chat)

      assertTrue(failure.expected.isInstance(error), "${failure.name}: $error")
      val stored = harness.library.messages(chat.id)
      assertEquals(listOf(MessageRole.Character, MessageRole.User, MessageRole.Character), stored.map { it.role })
      assertEquals("Hello, Ada.", stored[1].shown.text, failure.name)
      assertEquals(SwipeState.Failed, stored[2].shown.state, failure.name)
    }
  }

  @Test
  fun aKeyEchoedBackByTheHostIsMaskedInEveryFormat() = runBlocking {
    ApiFormat.entries.forEach { format ->
      val error = failedWith(harness.chat("key-echo") { it.copy(format = format) })

      val rejected = assertIs<ModelApiError.KeyRejected>(error, "$format")
      assertContains(rejected.body, MASK, message = "$format")
      assertFalse(TEST_KEY in rejected.body, "$format")
      val said = rejected.hostMessage.orEmpty()
      assertContains(said, MASK, message = "$format")
      assertFalse(TEST_KEY in said, "$format")
    }
  }

  @Test
  fun aFailedReplyNamesItsLogAndItsFailureIsHeldInMemoryForIt() = runBlocking {
    val chat = harness.chat("500")
    harness.sent(chat.id)
    val live = assertIs<LiveReply.Failed>(harness.settled(chat.id))

    val logId = assertNotNull(live.logId)
    val log = assertNotNull(harness.library.contextLogs.log(logId).first())
    assertEquals(RequestFailure.HostError, log.summary.failure)
    val held = assertNotNull(harness.library.contextLogs.failureOf(logId).first())
    assertEquals(live.failure, held.failure)
    assertEquals(live.connection, held.connection)
    assertEquals(chat.connectionId, held.connection.id)
  }

  @Test
  fun aFailedReplyKeepsItsLogIdWithTheStoredSwipe() = runBlocking {
    val chat = harness.chat("500")
    harness.sent(chat.id)
    val live = assertIs<LiveReply.Failed>(harness.settled(chat.id))

    val stored = harness.library.messages(chat.id).last().shown

    assertEquals(SwipeEnd.Failed(assertNotNull(live.logId)), stored.end)
  }

  @Test
  fun aRefusedReplyIsKeptAsAFailedSwipe() = runBlocking {
    val chat = harness.chat("refusal")
    val messageId = harness.sent(chat.id)

    val failed = assertIs<LiveReply.Failed>(harness.settled(chat.id))
    assertEquals(
      LiveReply.Failed(messageId, ReplyKind.Reply, ReplyFailure.Refused, failed.connection, failed.logId),
      failed,
    )
    assertEquals(chat.connectionId, failed.connection.id)
    assertEquals(SwipeState.Failed, harness.library.messages(chat.id).last().shown.state)
  }

  @Test
  fun aStreamTheHostCutsOffIsKeptUnfinished() = runBlocking {
    val chat = harness.chat("cut-off")
    val messageId = harness.sent(chat.id)

    assertEquals(LiveReply.Unfinished(messageId, ReplyKind.Reply, UnfinishedWhy.StreamEnded), harness.settled(chat.id))
    assertEquals(SwipeState.Unfinished, harness.library.messages(chat.id).last().shown.state)
  }

  @Test
  fun aReplyThatHitsTheTokenLimitIsComplete() = runBlocking {
    val chat = harness.chat("length")
    harness.sent(chat.id)

    harness.settled(chat.id)

    assertEquals(SwipeState.Complete, harness.library.messages(chat.id).last().shown.state)
  }

  @Test
  fun aKeyThatCannotBeOpenedRefusesTheSendAndAddsNoMessage() = runBlocking {
    val chat = harness.chat()
    val connectionId = checkNotNull(chat.connectionId)
    assertEquals(KeyFileResult.Done, harness.library.connections.vault.erase(connectionId))

    val result = assertIs<ReplyStartResult.KeysNotReady>(harness.writer.send(chat.id, "Hi"))

    assertEquals(ModelApiError.KeysMissing(HeldSecrets.Key), result.error)
    assertEquals(listOf(MessageRole.Character), harness.library.messages(chat.id).map { it.role })
    assertEquals(emptyList(), harness.stub.recordedRequests())
  }

  @Test
  fun heldFailuresSurviveLaterSendsDropOnDeleteAndStayThroughRecallForUndo() = runBlocking {
    val chat = harness.chat("500")
    val firstId = harness.sent(chat.id)
    val firstLive = assertIs<LiveReply.Failed>(harness.settled(chat.id))
    val secondId = harness.sent(chat.id, "Again.")
    val secondLive = assertIs<LiveReply.Failed>(harness.settled(chat.id))
    val stored = harness.library.messages(chat.id)
    val firstSwipeId = stored.single { it.id == firstId }.shown.id
    val secondSwipeId = stored.single { it.id == secondId }.shown.id

    val both = harness.writer.failuresOf(chat.id).first()
    assertEquals(HeldFailure(firstLive.failure, firstLive.connection), both[firstSwipeId])
    assertEquals(HeldFailure(secondLive.failure, secondLive.connection), both[secondSwipeId])

    val recalled = assertIs<RecallResult.Recalled>(harness.removals.recall(chat.id, secondId))
    val afterRecall = harness.writer.failuresOf(chat.id).first()
    assertEquals(HeldFailure(secondLive.failure, secondLive.connection), afterRecall[secondSwipeId])

    assertEquals(MessageActionResult.Done, harness.library.messageActions.undoRecall(recalled.undo))
    val restoredSwipeId = harness.library.messages(chat.id).single { it.id == secondId }.shown.id
    assertEquals(secondSwipeId, restoredSwipeId)

    assertIs<RecallResult.Recalled>(harness.removals.recall(chat.id, secondId))
    assertEquals(MessageActionResult.Done, harness.removals.deleteMessages(chat.id, setOf(firstId)))
    val afterDelete = harness.writer.failuresOf(chat.id).first()
    assertNull(afterDelete[firstSwipeId])
    assertNotNull(afterDelete[secondSwipeId])

    assertEquals(ReplyDeleteResult.Done(ChatDeleteResult.Deleted), harness.writer.delete(chat.id))
    assertEquals(emptyMap(), harness.writer.failuresOf(chat.id).first())
  }

  @Test
  fun heldFailureSurvivesAfterItsContextLogIsEvictedByLaterRequests() = runBlocking {
    val chat = harness.chat("500")
    val firstId = harness.sent(chat.id)
    val firstLive = assertIs<LiveReply.Failed>(harness.settled(chat.id))
    val firstLogId = assertNotNull(firstLive.logId)
    val firstSwipeId = harness.library.messages(chat.id).single { it.id == firstId }.shown.id

    repeat(20) { index ->
      harness.sent(chat.id, "Later $index")
      harness.settled(chat.id)
    }

    assertNull(harness.library.contextLogs.failureOf(firstLogId).first())
    assertEquals(
      HeldFailure(firstLive.failure, firstLive.connection),
      harness.writer.failuresOf(chat.id).first()[firstSwipeId],
    )
  }
}
