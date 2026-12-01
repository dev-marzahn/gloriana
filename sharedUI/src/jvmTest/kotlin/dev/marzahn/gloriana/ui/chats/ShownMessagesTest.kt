package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class ShownMessagesTest {
  private val greeting = stored(0, MessageRole.Character, "Hello.")
  private val sent = stored(1, MessageRole.User, "Hi.")
  private val replyId = Uuid.random()

  private fun stored(position: Long, role: MessageRole, text: String) =
    ChatMessage(Uuid.random(), position, role, null, false, Swipe(0, text, "", SwipeState.Complete))

  @Test
  fun aReplyBeingWrittenIsShownAfterTheStoredMessagesBeforeItIsStored() {
    val live = LiveReply.Writing(replyId, ReplyKind.Reply, ReplyText("Mira looks", ""))

    val shown = shownMessages(listOf(greeting, sent), live)

    assertEquals(ShownMessage(replyId, false, "Mira looks", MessageLook.Writing), shown.last())
    assertEquals(3, shown.size)
  }

  @Test
  fun aReplyThatFailedBeforeItWasStoredStillShowsItsFailure() {
    val live = LiveReply.Failed(replyId, ReplyKind.Reply, ReplyFailure.NotSavedStorageFull)

    val shown = shownMessages(listOf(greeting, sent), live)

    assertEquals(ShownMessage(replyId, false, "", MessageLook.Failed(ReplyFailure.NotSavedStorageFull)), shown.last())
  }

  @Test
  fun aStoredReplyIsShownOnceWithTheLiveText() {
    val reply = stored(2, MessageRole.Character, "")
    val live = LiveReply.Writing(reply.id, ReplyKind.Reply, ReplyText("Mira looks up.", ""))

    val shown = shownMessages(listOf(greeting, sent, reply), live)

    assertEquals(listOf(greeting.id, sent.id, reply.id), shown.map { it.id })
    assertEquals("Mira looks up.", shown.last().text)
  }
}
