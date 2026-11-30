package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatSummary
import dev.marzahn.gloriana.logic.chat.LatestMessage
import dev.marzahn.gloriana.logic.chat.SwipeState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ChatRowLinesTest {
  private fun summary(state: SwipeState? = SwipeState.Complete, connected: Boolean = true) = ChatSummary(
    id = Uuid.random(),
    title = "Wren",
    characterId = Uuid.random(),
    connectionId = Uuid.random().takeIf { connected },
    latest = state?.let { LatestMessage(it, Instant.fromEpochMilliseconds(1)) },
    latestText = null,
  )

  @Test
  fun aSettledCompleteReplyHasNoStatus() {
    assertNull(summary().status(live = null))
  }

  @Test
  fun aRunningReplyComesFirst() {
    val failedAndUnconnected = summary(state = SwipeState.Failed, connected = false)

    assertEquals(ChatRowStatus.Writing, failedAndUnconnected.status(ChatRowStatus.Writing))
  }

  @Test
  fun aFailedReplyComesBeforeNoConnection() {
    assertEquals(ChatRowStatus.Failed, summary(state = SwipeState.Failed, connected = false).status(null))
    assertEquals(ChatRowStatus.Failed, summary(connected = false).status(ChatRowStatus.Failed))
  }

  @Test
  fun noConnectionComesBeforeAnUnfinishedReply() {
    assertEquals(ChatRowStatus.NoConnection, summary(state = SwipeState.Unfinished, connected = false).status(null))
    assertEquals(ChatRowStatus.NoConnection, summary(state = null, connected = false).status(null))
  }

  @Test
  fun anUnfinishedOrStoppedReplyShowsLast() {
    assertEquals(ChatRowStatus.Unfinished, summary(state = SwipeState.Unfinished).status(null))
    assertEquals(ChatRowStatus.Unfinished, summary().status(ChatRowStatus.Unfinished))
  }
}
