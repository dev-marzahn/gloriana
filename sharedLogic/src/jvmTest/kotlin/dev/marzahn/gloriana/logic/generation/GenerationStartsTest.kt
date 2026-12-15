package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.FailedNewSwipe
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.RecallResult
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelApiError
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.stubhost.PLAIN_REPLY
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private const val GREETING = "Hello, User. I am Ada."
private const val SENT = "Hello, Ada."

private fun grewPastTheReply(text: String) = text.startsWith("$PLAIN_REPLY ") && text.length > PLAIN_REPLY.length + 1

class GenerationStartsTest {
  @TempDir
  lateinit var directory: Path

  private val hostFails = AtomicBoolean(false)
  private val failingOnDemand: (ModelApi) -> ModelApi = { api ->
    ModelApi { sections, connection ->
      if (hostFails.get()) flowOf(ModelEvent.Failed(ModelApiError.Unreachable)) else api.reply(sections, connection)
    }
  }
  private val harness by lazy { ReplyHarness(directory, modelApi = failingOnDemand) }
  private val writer by lazy { harness.writer }
  private val impersonations by lazy { harness.impersonations }
  private val removals by lazy { harness.removals }

  @AfterEach
  fun close() = harness.close()

  private suspend fun messages(chatId: Uuid) = harness.library.messages(chatId)

  private suspend fun lastSwipeIndex(messageId: Uuid) =
    harness.library.database.swipeDraftDao().lastSwipeIndex(messageId)

  private suspend fun drafts() = harness.library.database.swipeDraftDao().all()

  private suspend fun requestKinds(chatId: Uuid) =
    harness.library.contextLogs.logs(chatId).first().map { it.kind }.reversed()

  private suspend fun newestLog(chatId: Uuid) = harness.library.contextLogs.logs(chatId).first().first()

  private suspend fun replied(chat: Chat): Uuid {
    val replyId = harness.sent(chat.id)
    harness.settled(chat.id)
    return replyId
  }

  private suspend fun continuationArrived(chatId: Uuid): String = writer.replies
    .mapNotNull { (it[chatId] as? LiveReply.Writing)?.arrived?.text }
    .first(::grewPastTheReply)

  private fun List<ChatMessage>.shown() = map { it.role to it.shown.text }

  @Test
  fun aSwipeAddsASwipeToTheLatestReplyAndShowsIt() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)

    assertEquals(ReplyStartResult.Started(replyId), writer.swipe(chat.id, replyId))

    assertNull(harness.settled(chat.id))
    val swiped = messages(chat.id).last().shown
    assertEquals(Swipe(swiped.id, 1, PLAIN_REPLY, "", SwipeEnd.Complete), swiped)
    assertEquals(listOf(RequestKind.Reply, RequestKind.Swipe), requestKinds(chat.id))
    assertEquals(emptyList(), drafts())
  }

  @Test
  fun aSwipeLogsWhoWroteTheMessageItAnswers() = runBlocking {
    val chat = harness.chat()
    replied(chat)
    val replyId = replied(chat)
    writer.swipe(chat.id, replyId)
    harness.settled(chat.id)
    assertEquals(SENT to MessageRole.User, newestLog(chat.id).let { it.latestMessage to it.latestMessageBy })

    val secondSent = messages(chat.id).last { it.role == MessageRole.User }
    assertEquals(MessageActionResult.Done, removals.deleteMessages(chat.id, setOf(secondSent.id)))
    assertEquals(ReplyStartResult.Started(replyId), writer.swipe(chat.id, replyId))
    harness.settled(chat.id)

    val answered = newestLog(chat.id).let { requireNotNull(it.latestMessage) to it.latestMessageBy }
    assertEquals(PLAIN_REPLY.take(answered.first.length) to MessageRole.Character, answered)
  }

  @Test
  fun aSwipeOrContinueOnAMessageThatIsNotTheLatestReplyIsRefused() = runBlocking {
    val chat = harness.chat()
    replied(chat)
    val (greeting, sent) = messages(chat.id)

    assertEquals(ReplyStartResult.MessageNotLive, writer.swipe(chat.id, greeting.id))
    assertEquals(ReplyStartResult.MessageNotLive, writer.swipe(chat.id, sent.id))
    assertEquals(ReplyStartResult.MessageNotLive, writer.continueMessage(chat.id, greeting.id))
    assertEquals(ReplyStartResult.MessageNotLive, writer.continueMessage(chat.id, sent.id))

    assertEquals(1, harness.stub.recordedRequests().size)
  }

  @Test
  fun theGreetingAloneCannotBeSwipedButCanBeContinued() = runBlocking {
    val chat = harness.chat()
    val greeting = messages(chat.id).single()

    assertEquals(ReplyStartResult.MessageNotLive, writer.swipe(chat.id, greeting.id))
    assertEquals(ReplyStartResult.Started(greeting.id), writer.continueMessage(chat.id, greeting.id))

    harness.settled(chat.id)
    assertEquals("$GREETING $PLAIN_REPLY", messages(chat.id).single().shown.text)
  }

  @Test
  fun aSecondStartWhileOneGeneratesSendsNothing() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    harness.gate.close(textsLetThrough = 1)
    assertEquals(ReplyStartResult.Started(replyId), writer.swipe(chat.id, replyId))
    harness.arrivedSome(chat.id)

    assertEquals(ReplyStartResult.ReplyRunning, writer.swipe(chat.id, replyId))
    assertEquals(ReplyStartResult.ReplyRunning, writer.continueMessage(chat.id, replyId))
    assertEquals(ReplyStartResult.ReplyRunning, impersonations.impersonate(chat.id))
    assertEquals(ReplyStartResult.ReplyRunning, writer.retry(chat.id))

    harness.gate.open()
    harness.settled(chat.id)
    assertEquals(2, harness.stub.recordedRequests().size)
    assertEquals(1, lastSwipeIndex(replyId))
  }

  @Test
  fun aSwipeOrContinueCannotStartWhileAnImpersonationGenerates() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    harness.gate.close()
    assertEquals(ReplyStartResult.Impersonating, impersonations.impersonate(chat.id))

    assertEquals(ReplyStartResult.ReplyRunning, writer.swipe(chat.id, replyId))
    assertEquals(ReplyStartResult.ReplyRunning, writer.continueMessage(chat.id, replyId))

    harness.gate.open()
    harness.impersonated(chat.id)
    assertEquals(0, lastSwipeIndex(replyId))
  }

  @Test
  fun aFailedSwipeIsKeptAndTheSwipeShownBeforeStaysShown() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    val before = messages(chat.id)
    hostFails.set(true)

    writer.swipe(chat.id, replyId)

    val settled = assertIs<LiveReply.Failed>(harness.settled(chat.id))
    val unreachable = ReplyFailure.Host(ModelApiError.Unreachable)
    val logId = harness.newestLogId(chat.id)
    assertEquals(LiveReply.Failed(replyId, ReplyKind.Swipe, unreachable, settled.connection, logId), settled)
    assertEquals(chat.connectionId, settled.connection.id)
    val after = messages(chat.id)
    val failedNew = assertNotNull(after.last().failedNewSwipe)
    val failedKept = before.last().copy(swipeCount = 2, failedNewSwipe = FailedNewSwipe(failedNew.swipeId, logId))
    assertEquals(before.dropLast(1) + failedKept, after)
    assertEquals(1, lastSwipeIndex(replyId))
    assertEquals(emptyList(), drafts())
  }

  @Test
  fun aSwipeWrittenAfterAFailedOneNoLongerReadsAsAFailedNewSwipe() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    hostFails.set(true)
    writer.swipe(chat.id, replyId)
    harness.settled(chat.id)
    hostFails.set(false)

    writer.swipe(chat.id, replyId)

    assertNull(harness.settled(chat.id))
    val reply = messages(chat.id).last()
    assertEquals(2, reply.shown.index)
    assertNull(reply.failedNewSwipe)
  }

  @Test
  fun showingTheFailedSwipeItselfNoLongerReadsAsAFailedNewSwipe() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    hostFails.set(true)
    writer.swipe(chat.id, replyId)
    harness.settled(chat.id)

    assertEquals(MessageActionResult.Done, harness.library.messageActions.showSwipe(replyId, 1))

    assertNull(messages(chat.id).last().failedNewSwipe)
  }

  @Test
  fun aContinueThatFailsAfterAFailedSwipeLeavesNoFailedNewSwipeToReadBack() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    hostFails.set(true)
    writer.swipe(chat.id, replyId)
    harness.settled(chat.id)

    writer.continueMessage(chat.id, replyId)

    assertEquals(ReplyKind.Continue, harness.settled(chat.id)?.kind)
    val reply = messages(chat.id).last()
    assertEquals(2, reply.swipeCount)
    assertNull(reply.failedNewSwipe)
  }

  @Test
  fun aContinueThatEndsAfterAFailedSwipeLeavesNoFailedNewSwipeToReadBack() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    hostFails.set(true)
    writer.swipe(chat.id, replyId)
    harness.settled(chat.id)
    hostFails.set(false)

    writer.continueMessage(chat.id, replyId)

    assertNull(harness.settled(chat.id))
    val reply = messages(chat.id).last()
    assertEquals(Swipe(reply.shown.id, 0, "$PLAIN_REPLY $PLAIN_REPLY", "", SwipeEnd.Complete), reply.shown)
    assertNull(reply.failedNewSwipe)
  }

  @Test
  fun anImpersonationThatFailsAfterAFailedSwipeKeepsTheFailedNewSwipe() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    hostFails.set(true)
    writer.swipe(chat.id, replyId)
    harness.settled(chat.id)

    impersonations.impersonate(chat.id)

    assertIs<LiveImpersonation.Failed>(harness.impersonated(chat.id))
    assertNotNull(messages(chat.id).last().failedNewSwipe)
  }

  @Test
  fun anImpersonationThatIsWrittenAfterAFailedSwipeKeepsTheFailedNewSwipe() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    hostFails.set(true)
    writer.swipe(chat.id, replyId)
    harness.settled(chat.id)
    hostFails.set(false)

    impersonations.impersonate(chat.id)

    assertIs<LiveImpersonation.Written>(harness.impersonated(chat.id))
    assertNotNull(messages(chat.id).last().failedNewSwipe)
  }

  @Test
  fun aContinueAddsTheNewTextToTheShownSwipe() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)

    assertEquals(ReplyStartResult.Started(replyId), writer.continueMessage(chat.id, replyId))

    assertNull(harness.settled(chat.id))
    val continued = messages(chat.id).last().shown
    assertEquals(Swipe(continued.id, 0, "$PLAIN_REPLY $PLAIN_REPLY", "", SwipeEnd.Complete), continued)
    assertEquals(0, lastSwipeIndex(replyId))
    assertEquals(listOf(RequestKind.Reply, RequestKind.Continue), requestKinds(chat.id))
    assertEquals("Ada" to PLAIN_REPLY, newestLog(chat.id).let { it.writesAs to it.latestMessage })
    assertEquals(emptyList(), drafts())
  }

  @Test
  fun aStoppedContinueKeepsWhatArrivedOnTheSwipeAndMarksItUnfinished() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    harness.gate.close(textsLetThrough = 1)
    writer.continueMessage(chat.id, replyId)
    val arrived = continuationArrived(chat.id)

    writer.stop(chat.id)

    assertEquals(LiveReply.Unfinished(replyId, ReplyKind.Continue, UnfinishedWhy.Stopped), harness.settled(chat.id))
    val shown = messages(chat.id).last().shown
    assertEquals(SwipeState.Unfinished, shown.state)
    assertTrue(grewPastTheReply(arrived))
    assertTrue(shown.text.startsWith(arrived))
    assertEquals(0, lastSwipeIndex(replyId))
  }

  @Test
  fun aContinuesSavedDraftHoldsTheJoinSoAReplyCutOffByACrashKeepsIt() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    harness.gate.close(textsLetThrough = 1)
    writer.continueMessage(chat.id, replyId)

    val saved = withTimeout(10.seconds) {
      var text = ""
      while (text.isEmpty()) {
        delay(20.milliseconds)
        text = drafts().singleOrNull()?.text.orEmpty()
      }
      text
    }

    assertTrue(saved.startsWith(" ") && !saved.startsWith("  "), saved)
    writer.stop(chat.id)
  }

  @Test
  fun aFailedContinueLeavesTheMessageAsItWas() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    val before = messages(chat.id)
    hostFails.set(true)

    writer.continueMessage(chat.id, replyId)

    val settled = assertIs<LiveReply.Failed>(harness.settled(chat.id))
    val unreachable = ReplyFailure.Host(ModelApiError.Unreachable)
    assertEquals(
      LiveReply.Failed(replyId, ReplyKind.Continue, unreachable, settled.connection, harness.newestLogId(chat.id)),
      settled,
    )
    assertEquals(chat.connectionId, settled.connection.id)
    assertEquals(before, messages(chat.id))
    assertEquals(0, lastSwipeIndex(replyId))
    assertEquals(emptyList(), drafts())
  }

  @Test
  fun anImpersonationComesBackForTheComposerAndWritesNoMessage() = runBlocking {
    val chat = harness.chat()
    replied(chat)
    val before = messages(chat.id)

    assertEquals(ReplyStartResult.Impersonating, impersonations.impersonate(chat.id))

    assertEquals(LiveImpersonation.Written(PLAIN_REPLY, cutOff = null), harness.impersonated(chat.id))
    assertEquals(before, messages(chat.id))
    assertEquals(listOf(RequestKind.Reply, RequestKind.Impersonate), requestKinds(chat.id))
    assertEquals("User", newestLog(chat.id).writesAs)
    assertNull(writer.replies.first()[chat.id])

    impersonations.forget(chat.id)
    assertNull(impersonations.impersonations.first()[chat.id])
  }

  @Test
  fun aStoppedImpersonationKeepsWhatArrived() = runBlocking {
    val chat = harness.chat()
    harness.gate.close(textsLetThrough = 1)
    impersonations.impersonate(chat.id)
    impersonations.impersonations.first { (it[chat.id] as? LiveImpersonation.Writing)?.arrived?.isNotEmpty() == true }

    writer.stop(chat.id)

    val written = assertIs<LiveImpersonation.Written>(harness.impersonated(chat.id))
    assertEquals(UnfinishedWhy.Stopped, written.cutOff)
    assertTrue(written.text.isNotEmpty() && PLAIN_REPLY.startsWith(written.text))
  }

  @Test
  fun aFailedImpersonationLeavesTheChatAsItWas() = runBlocking {
    val chat = harness.chat()
    replied(chat)
    val before = messages(chat.id)
    hostFails.set(true)

    impersonations.impersonate(chat.id)

    val impersonated = assertIs<LiveImpersonation.Failed>(harness.impersonated(chat.id))
    assertEquals(ReplyFailure.Host(ModelApiError.Unreachable), impersonated.failure)
    assertEquals(chat.connectionId, impersonated.connection.id)
    assertEquals(before, messages(chat.id))
  }

  @Test
  fun deletingAMessageWhileItsReplyGeneratesStopsTheReplyAndDiscardsIt() = runBlocking {
    val chat = harness.chat()
    harness.gate.close(textsLetThrough = 1)
    val replyId = harness.sent(chat.id)
    harness.arrivedSome(chat.id)

    assertEquals(MessageActionResult.Done, removals.deleteMessages(chat.id, setOf(replyId)))

    assertNull(harness.settled(chat.id))
    assertEquals(listOf(MessageRole.Character to GREETING, MessageRole.User to SENT), messages(chat.id).shown())
    assertEquals(emptyList(), drafts())
    harness.gate.open()
    assertTrue(harness.library.leftoverDrafts.keepAsUnfinished())
    assertEquals(2, messages(chat.id).size)
  }

  @Test
  fun deletingASwipedMessageWhileTheSwipeGeneratesDiscardsTheSwipe() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    harness.gate.close(textsLetThrough = 1)
    writer.swipe(chat.id, replyId)
    harness.arrivedSome(chat.id)

    assertEquals(MessageActionResult.Done, removals.deleteMessages(chat.id, setOf(replyId)))

    assertNull(harness.settled(chat.id))
    assertEquals(listOf(MessageRole.Character to GREETING, MessageRole.User to SENT), messages(chat.id).shown())
    assertEquals(emptyList(), drafts())
  }

  @Test
  fun aRecallThatTakesTheGeneratingMessageDiscardsTheReply() = runBlocking {
    val chat = harness.chat()
    harness.gate.close(textsLetThrough = 1)
    harness.sent(chat.id)
    harness.arrivedSome(chat.id)
    val sent = messages(chat.id)[1]

    val recalled = removals.recall(chat.id, sent.id)

    assertIs<RecallResult.Recalled>(recalled)
    assertEquals(SENT, recalled.undo.composerText)
    assertNull(harness.settled(chat.id))
    assertEquals(listOf(MessageRole.Character to GREETING), messages(chat.id).shown())
    assertEquals(emptyList(), drafts())
  }

  @Test
  fun deletingOtherMessagesLeavesTheReplyGenerating() = runBlocking {
    val chat = harness.chat()
    harness.gate.close(textsLetThrough = 1)
    val replyId = harness.sent(chat.id)
    harness.arrivedSome(chat.id)
    val greeting = messages(chat.id).first()

    assertEquals(MessageActionResult.Done, removals.deleteMessages(chat.id, setOf(greeting.id)))

    harness.gate.open()
    assertNull(harness.settled(chat.id))
    val kept = messages(chat.id).single { it.id == replyId }.shown
    assertEquals(Swipe(kept.id, 0, PLAIN_REPLY, "", SwipeEnd.Complete), kept)
  }

  @Test
  fun deletingAMessageWhileAnImpersonationGeneratesLeavesTheImpersonationRunning() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    harness.gate.close()
    impersonations.impersonate(chat.id)

    assertEquals(MessageActionResult.Done, removals.deleteMessages(chat.id, setOf(replyId)))

    harness.gate.open()
    assertEquals(LiveImpersonation.Written(PLAIN_REPLY, cutOff = null), harness.impersonated(chat.id))
  }

  private suspend fun keptWhenNotRemoved(remove: suspend (Chat, Uuid) -> Any, expected: Any) {
    val chat = harness.chat()
    harness.gate.close(textsLetThrough = 1)
    val replyId = harness.sent(chat.id)
    harness.arrivedSome(chat.id)

    assertEquals(expected, remove(chat, replyId))

    assertEquals(LiveReply.Unfinished(replyId, ReplyKind.Reply, UnfinishedWhy.Stopped), harness.settled(chat.id))
    val shown = messages(chat.id).last().shown
    assertEquals(SwipeState.Unfinished, shown.state)
    assertTrue(shown.text.isNotEmpty() && PLAIN_REPLY.startsWith(shown.text))
    assertEquals(emptyList(), drafts())
    harness.gate.open()
  }

  @Test
  fun aDeleteThatFailsWhileTheReplyGeneratesKeepsWhatArrivedAsUnfinished() = runBlocking {
    keptWhenNotRemoved({ chat, replyId ->
      harness.library.faults.failing = ChatWritePoint.MessageSwipesRemoved
      removals.deleteMessages(chat.id, setOf(replyId))
    }, expected = MessageActionResult.Failed)
  }

  @Test
  fun aDeleteThatComesBackGoneWhileTheReplyGeneratesKeepsWhatArrivedAsUnfinished() = runBlocking {
    keptWhenNotRemoved({ chat, replyId ->
      removals.deleteMessages(chat.id, setOf(replyId, Uuid.random()))
    }, expected = MessageActionResult.Gone)
  }

  @Test
  fun aRecallThatFailsWhileTheReplyGeneratesKeepsWhatArrivedAsUnfinished() = runBlocking {
    keptWhenNotRemoved({ chat, _ ->
      harness.library.faults.failing = ChatWritePoint.MessageSwipesRemoved
      removals.recall(chat.id, messages(chat.id)[1].id)
    }, expected = RecallResult.Failed)
  }

  @Test
  fun aDeleteThatFailsWhileAContinueGeneratesKeepsTheArrivedContinuationOnTheSameSwipe() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    harness.gate.close(textsLetThrough = 1)
    writer.continueMessage(chat.id, replyId)
    continuationArrived(chat.id)
    harness.library.faults.failing = ChatWritePoint.MessageSwipesRemoved

    assertEquals(MessageActionResult.Failed, removals.deleteMessages(chat.id, setOf(replyId)))

    assertEquals(LiveReply.Unfinished(replyId, ReplyKind.Continue, UnfinishedWhy.Stopped), harness.settled(chat.id))
    val shown = messages(chat.id).last().shown
    assertEquals(0 to SwipeState.Unfinished, shown.index to shown.state)
    assertTrue(shown.text.length > PLAIN_REPLY.length && shown.text.startsWith(PLAIN_REPLY))
    assertEquals(0, lastSwipeIndex(replyId))
    assertEquals(emptyList(), drafts())
    harness.gate.open()
  }

  private suspend fun failedLive(kind: ReplyKind): Pair<Chat, Uuid> {
    val chat = harness.chat()
    val failedId = when (kind) {
      ReplyKind.Reply -> failing { harness.sent(chat.id) }
      ReplyKind.Swipe -> replied(chat).also { failing { writer.swipe(chat.id, it) } }
      ReplyKind.Continue -> replied(chat).also { failing { writer.continueMessage(chat.id, it) } }
    }
    assertIs<LiveReply.Failed>(harness.settled(chat.id))
    hostFails.set(false)
    return chat to failedId
  }

  private suspend fun <T> failing(start: suspend () -> T): T {
    hostFails.set(true)
    return start()
  }

  private suspend fun liveReply(chatId: Uuid) = writer.replies.first()[chatId]

  private val everyKind = listOf(ReplyKind.Reply, ReplyKind.Swipe, ReplyKind.Continue)

  @Test
  fun recallingTheMessageAFailedReplyAnswersForgetsTheFailure() = runBlocking {
    for (kind in everyKind) {
      val (chat, _) = failedLive(kind)

      assertIs<RecallResult.Recalled>(removals.recall(chat.id, messages(chat.id)[1].id))

      assertNull(liveReply(chat.id), "$kind")
    }
  }

  @Test
  fun deletingTheMessageThatFailedForgetsTheFailure() = runBlocking {
    for (kind in everyKind) {
      val (chat, failedId) = failedLive(kind)

      assertEquals(MessageActionResult.Done, removals.deleteMessages(chat.id, setOf(failedId)))

      assertNull(liveReply(chat.id), "$kind")
    }
  }

  @Test
  fun deletingAnotherMessageKeepsTheFailure() = runBlocking {
    for (kind in everyKind) {
      val (chat, failedId) = failedLive(kind)
      val greeting = messages(chat.id).first()

      assertEquals(MessageActionResult.Done, removals.deleteMessages(chat.id, setOf(greeting.id)))

      assertEquals(failedId to kind, liveReply(chat.id)?.let { it.messageId to it.kind })
    }
  }

  @Test
  fun aRecallOfAMessageFromAnotherChatLeavesTheReplyGenerating() = runBlocking {
    val chat = harness.chat()
    val elsewhere = messages(harness.chat().id).single()
    harness.gate.close(textsLetThrough = 1)
    val replyId = harness.sent(chat.id)
    harness.arrivedSome(chat.id)

    assertEquals(RecallResult.Gone, removals.recall(chat.id, elsewhere.id))

    harness.gate.open()
    assertNull(harness.settled(chat.id))
    val kept = messages(chat.id).single { it.id == replyId }.shown
    assertEquals(Swipe(kept.id, 0, PLAIN_REPLY, "", SwipeEnd.Complete), kept)
  }

  @Test
  fun aHiddenMessageCannotBeContinued() = runBlocking {
    val chat = harness.chat()
    val replyId = replied(chat)
    harness.library.messageActions.setHidden(chat.id, setOf(replyId), hidden = true)

    assertEquals(ReplyStartResult.MessageNotLive, writer.continueMessage(chat.id, replyId))

    assertEquals(1, harness.stub.recordedRequests().size)
  }
}
