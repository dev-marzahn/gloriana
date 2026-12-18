package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.FailedNewSwipe
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.generation.HeldFailure
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class ShownMessagesTest {
  private val greeting = stored(0, MessageRole.Character, "Hello.")
  private val sent = stored(1, MessageRole.User, "Hi.")
  private val replyId = Uuid.random()
  private val failedWithNoLog = SwipeEnd.Failed(logId = null)
  private val failedNewWithNoLog = FailedNewSwipe(Uuid.random(), logId = null)

  private fun stored(
    position: Long,
    role: MessageRole,
    text: String,
    swipes: Int = 1,
    shownIndex: Int = 0,
    hidden: Boolean = false,
    failedNewSwipe: FailedNewSwipe? = null,
  ) = ChatMessage(
    Uuid.random(),
    position,
    role,
    null,
    hidden,
    Swipe(Uuid.random(), shownIndex, text, "", SwipeEnd.Complete),
    swipes,
    failedNewSwipe,
  )

  @Test
  fun aReplyBeingWrittenIsShownAfterTheStoredMessagesBeforeItIsStored() {
    val live = LiveReply.Writing(replyId, ReplyKind.Reply, ReplyText("Mira looks", ""))

    val shown = shownMessages(listOf(greeting, sent), live)

    val expected = ShownMessage(
      replyId,
      false,
      "Mira looks",
      MessageLook.Writing,
      false,
      ShownSwipe(index = 0, count = 1),
      SwipeControlMode.SwitchOrNew,
      null,
      position = null,
      reasoning = "",
    )
    assertEquals(expected, shown.last())
    assertEquals(3, shown.size)
  }

  private val connection = testConnection()

  private fun reason(failure: ReplyFailure) = FailureReason.Known(failure, connection)

  @Test
  fun aReplyThatFailedBeforeItWasStoredStillShowsItsFailure() {
    val failure = ReplyFailure.NotSavedStorageFull
    val live = LiveReply.Failed(replyId, ReplyKind.Reply, failure, connection, logId = null)

    val shown = shownMessages(listOf(greeting, sent), live)

    assertEquals(MessageLook.Failed(reason(failure), logId = null), shown.last().look)
  }

  @Test
  fun aStoredReplyIsShownOnceWithTheLiveText() {
    val reply = stored(2, MessageRole.Character, "")
    val live = LiveReply.Writing(reply.id, ReplyKind.Reply, ReplyText("Mira looks up.", ""))

    val shown = shownMessages(listOf(greeting, sent, reply), live)

    assertEquals(listOf(greeting.id, sent.id, reply.id), shown.map { it.id })
    assertEquals("Mira looks up.", shown.last().text)
  }

  @Test
  fun aHiddenMessageIsShownMarkedHidden() {
    val hidden = stored(1, MessageRole.User, "Hi.", hidden = true)

    val shown = shownMessages(listOf(greeting, hidden), null)

    assertEquals(listOf(false, true), shown.map { it.hidden })
  }

  @Test
  fun theGreetingHasNoSwipeControlButTheLatestWrittenReplyHasOneOfOne() {
    val reply = stored(2, MessageRole.Character, "Mira looks up.")

    val shown = shownMessages(listOf(greeting, sent, reply), null)

    assertNull(shown.first().swipeControl)
    assertNull(shown[1].swipeControl)
    assertEquals(ShownSwipe(index = 0, count = 1), shown.last().swipe)
    assertEquals(SwipeControlMode.SwitchOrNew, shown.last().swipeControl)
  }

  @Test
  fun anOlderCharacterMessageWithSwipesHasNoSwipeControlUntilItBecomesLastAgain() {
    val older = stored(2, MessageRole.Character, "Second take.", swipes = 3, shownIndex = 1)
    val next = stored(3, MessageRole.User, "And then?")

    val withTrailingUser = shownMessages(listOf(greeting, sent, older, next), null)

    assertNull(withTrailingUser[2].swipeControl)
    assertEquals(ShownSwipe(index = 1, count = 3), withTrailingUser[2].swipe)
    assertEquals(3, withTrailingUser[2].storedSwipes)
    assertEquals(1, withTrailingUser[2].shownSwipeIndex)

    val afterDelete = shownMessages(listOf(greeting, sent, older), null)

    assertEquals(ShownSwipe(index = 1, count = 3), afterDelete.last().swipe)
    assertEquals(SwipeControlMode.SwitchOrNew, afterDelete.last().swipeControl)
  }

  @Test
  fun aMultiSwipeGreetingShowsSwipesOnlyWhileLastAndNeverAllowsNewSwipe() {
    val multiGreeting = stored(0, MessageRole.Character, "First greeting.", swipes = 2, shownIndex = 0)

    assertNull(shownMessages(listOf(greeting), null).single().swipeControl)
    val shownMulti = shownMessages(listOf(multiGreeting), null).single()
    assertEquals(ShownSwipe(index = 0, count = 2), shownMulti.swipe)
    assertEquals(SwipeControlMode.SwitchOnly, shownMulti.swipeControl)
    assertNull(shownMessages(listOf(multiGreeting, sent), null).first().swipeControl)
  }

  @Test
  fun anUnstoredLiveReplyTakesLatestAwayFromTheStoredMessagesBeforeIt() {
    val previous = stored(2, MessageRole.Character, "Earlier reply.", swipes = 2, shownIndex = 1)
    val live = LiveReply.Writing(replyId, ReplyKind.Reply, ReplyText("Streaming", ""))

    val shown = shownMessages(listOf(greeting, sent, previous), live)

    assertNull(shown[2].swipeControl)
    assertEquals(ShownSwipe(index = 1, count = 2), shown[2].swipe)
    assertEquals(ShownSwipe(index = 0, count = 1), shown.last().swipe)
    assertEquals(SwipeControlMode.SwitchOrNew, shown.last().swipeControl)
  }

  @Test
  fun aNewSwipeBeingWrittenCountsItselfAndShowsItsText() {
    val reply = stored(2, MessageRole.Character, "First take.", swipes = 2, shownIndex = 1)
    val live = LiveReply.Writing(reply.id, ReplyKind.Swipe, ReplyText("Third", ""))

    val shown = shownMessages(listOf(greeting, sent, reply), live).last()

    assertEquals(ShownSwipe(index = 2, count = 3), shown.swipe)
    assertEquals(SwipeControlMode.SwitchOrNew, shown.swipeControl)
    assertEquals(3, shown.storedSwipes)
    assertEquals(2, shown.shownSwipeIndex)
    assertEquals("Third", shown.text)
    assertEquals(MessageLook.Writing, shown.look)
  }

  @Test
  fun copyingAShownMessageKeepsDerivedSwipeCountsInSync() {
    val reply = stored(2, MessageRole.Character, "Second take.", swipes = 3, shownIndex = 1)
    val shown = shownMessages(listOf(greeting, sent, reply), live = null).last()

    val updated = shown.copy(swipe = ShownSwipe(index = 3, count = 4))
    assertEquals(4, updated.storedSwipes)
    assertEquals(3, updated.shownSwipeIndex)

    val hiddenControl = shown.copy(swipeControl = null)
    assertNull(hiddenControl.swipeControl)
    assertEquals(3, hiddenControl.storedSwipes)
    assertEquals(1, hiddenControl.shownSwipeIndex)
  }

  @Test
  fun aStoredFailedNewSwipeOnTheLatestReplyShowsItsFailureWithNoCause() {
    val reply = stored(2, MessageRole.Character, "First take.", swipes = 2, failedNewSwipe = failedNewWithNoLog)

    val shown = shownMessages(listOf(greeting, sent, reply), live = null).last()

    assertEquals(SideFailure.NewSwipe(FailureReason.AfterRestart, logId = null), shown.sideFailure)
    assertEquals(MessageLook.Complete, shown.look)
  }

  @Test
  fun aStoredFailedReplyNamesTheLogOfTheRequestThatWroteIt() {
    val logId = Uuid.random()
    val reply = stored(2, MessageRole.Character, "").let {
      it.copy(shown = it.shown.copy(end = SwipeEnd.Failed(logId)))
    }

    val shown = shownMessages(listOf(greeting, sent, reply), live = null).last()

    assertEquals(MessageLook.Failed(FailureReason.AfterRestart, logId = logId), shown.look)
  }

  @Test
  fun aStoredFailedNewSwipeNamesTheLogOfItsRequest() {
    val logId = Uuid.random()
    val reply = stored(
      2,
      MessageRole.Character,
      "First take.",
      swipes = 2,
      failedNewSwipe = FailedNewSwipe(Uuid.random(), logId),
    )

    val shown = shownMessages(listOf(greeting, sent, reply), live = null).last()

    assertEquals(SideFailure.NewSwipe(FailureReason.AfterRestart, logId = logId), shown.sideFailure)
  }

  @Test
  fun aStoredFailedNewSwipeOnAnOlderReplyShowsNoFailure() {
    val older = stored(1, MessageRole.Character, "First take.", swipes = 2, failedNewSwipe = failedNewWithNoLog)
    val later = stored(2, MessageRole.User, "Hi.")

    assertNull(shownMessages(listOf(greeting, older, later), live = null)[1].sideFailure)
  }

  @Test
  fun aNewSwipeWrittenAfterAStoredFailedOneShowsNoFailureWhileItIsWritten() {
    val reply = stored(2, MessageRole.Character, "First take.", swipes = 2, failedNewSwipe = failedNewWithNoLog)
    val live = LiveReply.Writing(reply.id, ReplyKind.Swipe, ReplyText("Third", ""))

    assertNull(shownMessages(listOf(greeting, sent, reply), live).last().sideFailure)
  }

  @Test
  fun aContinueBeingWrittenShowsTheWholeTextAsContinuing() {
    val reply = stored(2, MessageRole.Character, "Mira looks")
    val live = LiveReply.Writing(reply.id, ReplyKind.Continue, ReplyText("Mira looks up.", ""))

    val shown = shownMessages(listOf(greeting, sent, reply), live).last()

    assertEquals("Mira looks up.", shown.text)
    assertEquals(MessageLook.Continuing, shown.look)
  }

  @Test
  fun aFailedSwipeOrContinueKeepsTheShownTextAndCarriesTheFailureBesideIt() {
    val reply = stored(2, MessageRole.Character, "Mira looks up.")
    val failure = ReplyFailure.NotSavedStorageFull
    val logId = Uuid.random()

    fun failedAs(kind: ReplyKind) =
      shownMessages(listOf(reply), LiveReply.Failed(reply.id, kind, failure, connection, logId)).last()
    val swipe = failedAs(ReplyKind.Swipe)
    val continued = failedAs(ReplyKind.Continue)

    assertEquals(MessageLook.Complete, swipe.look)
    assertEquals("Mira looks up.", swipe.text)
    assertEquals(SideFailure.NewSwipe(reason(failure), logId), swipe.sideFailure)
    assertEquals(SideFailure.Continue(reason(failure), logId), continued.sideFailure)
  }

  @Test
  fun aSwipeThatFailsWhileAFailedSwipeIsShownDrawsOneFailedReplyWithItsReasonAndNoSideFailure() {
    val failure = ReplyFailure.NotSavedStorageFull
    val keptFailed = stored(2, MessageRole.Character, "", swipes = 2).let {
      it.copy(shown = it.shown.copy(end = failedWithNoLog))
    }
    val newFailed = keptFailed.copy(shown = Swipe(Uuid.random(), 1, "", "", failedWithNoLog))
    val live = { message: ChatMessage ->
      LiveReply.Failed(message.id, ReplyKind.Swipe, failure, connection, logId = null)
    }

    val shownNew = shownMessages(listOf(newFailed), live(newFailed)).single()
    val shownKept = shownMessages(listOf(keptFailed), live(keptFailed), swipeShownWhenFailed = 0).single()

    assertEquals(MessageLook.Failed(reason(failure), logId = null) to null, shownNew.look to shownNew.sideFailure)
    assertEquals(MessageLook.Failed(reason(failure), logId = null) to null, shownKept.look to shownKept.sideFailure)
  }

  @Test
  fun anOlderFailedSwipeShownBesideANewSwipesFailureDrawsOneFailedReplyWithNoSideFailure() {
    val failure = ReplyFailure.NotSavedStorageFull
    val reply = stored(2, MessageRole.Character, "", swipes = 4, shownIndex = 2).let {
      it.copy(shown = it.shown.copy(end = failedWithNoLog))
    }
    val live = LiveReply.Failed(reply.id, ReplyKind.Swipe, failure, connection, logId = null)

    val shown = shownMessages(listOf(reply), live, swipeShownWhenFailed = 1).single()

    assertEquals(MessageLook.Failed(FailureReason.AfterRestart, logId = null) to null, shown.look to shown.sideFailure)
  }

  @Test
  fun anOlderFailedSwipeShownWhileAStoredNewSwipeFailedDrawsOneFailedReplyWithNoSideFailure() {
    val reply = stored(2, MessageRole.Character, "", swipes = 4, shownIndex = 1, failedNewSwipe = failedNewWithNoLog)
      .let { it.copy(shown = it.shown.copy(end = failedWithNoLog)) }

    val shown = shownMessages(listOf(reply), live = null).single()

    assertEquals(MessageLook.Failed(FailureReason.AfterRestart, logId = null) to null, shown.look to shown.sideFailure)
  }

  @Test
  fun goingBackToTheSwipeShownWhenTheNewOneFailedShowsTheFailureBesideItAgain() {
    val failure = ReplyFailure.NotSavedStorageFull
    val reply = stored(2, MessageRole.Character, "Mira looks up.", swipes = 4, shownIndex = 1)
    val live = LiveReply.Failed(reply.id, ReplyKind.Swipe, failure, connection, logId = null)

    val shown = shownMessages(listOf(reply), live, swipeShownWhenFailed = 1).single()

    assertEquals(
      MessageLook.Complete to SideFailure.NewSwipe(reason(failure), logId = null),
      shown.look to shown.sideFailure,
    )
  }

  @Test
  fun earlierFailedReplyAndSwipeKeepTheirHeldReasonsWhileUnheldOnesUseRestartWords() {
    val firstFailure = ReplyFailure.Refused
    val swipeFailure = ReplyFailure.GlorianaProblem
    val firstLog = Uuid.random()
    val swipeLog = Uuid.random()
    val failedNewSwipeId = Uuid.random()
    val earlierFailed = stored(2, MessageRole.Character, "").let {
      it.copy(shown = it.shown.copy(end = SwipeEnd.Failed(firstLog)))
    }
    val unheldFailed = stored(3, MessageRole.Character, "").let {
      it.copy(shown = it.shown.copy(end = SwipeEnd.Failed(logId = null)))
    }
    val latestWithFailedSwipe = stored(
      4,
      MessageRole.Character,
      "First take.",
      swipes = 2,
      failedNewSwipe = FailedNewSwipe(failedNewSwipeId, swipeLog),
    )
    val failures = mapOf(
      earlierFailed.shown.id to HeldFailure(firstFailure, connection),
      failedNewSwipeId to HeldFailure(swipeFailure, connection),
    )

    val shown = shownMessages(
      listOf(greeting, sent, earlierFailed, unheldFailed, latestWithFailedSwipe),
      live = null,
      failures = failures,
    )

    assertEquals(MessageLook.Failed(reason(firstFailure), firstLog), shown[2].look)
    assertEquals(MessageLook.Failed(FailureReason.AfterRestart, logId = null), shown[3].look)
    assertEquals(SideFailure.NewSwipe(reason(swipeFailure), swipeLog), shown[4].sideFailure)
  }
}
