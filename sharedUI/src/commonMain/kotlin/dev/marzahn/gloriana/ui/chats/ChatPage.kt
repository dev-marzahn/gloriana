package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.UnfinishedWhy
import dev.marzahn.gloriana.logic.keys.KeysBlocked
import dev.marzahn.gloriana.ui.files.ExportState
import kotlin.uuid.Uuid

sealed interface MessageLook {
  data object Complete : MessageLook

  data object Writing : MessageLook

  data class Failed(val failure: ReplyFailure?) : MessageLook

  data class Unfinished(val why: UnfinishedWhy?) : MessageLook
}

data class ShownMessage(val id: Uuid, val byUser: Boolean, val text: String, val look: MessageLook)

sealed interface ChatSpeaker {
  val picture: ChatRowPicture

  data class Of(val id: Uuid, val name: String, val avatarPath: String?) : ChatSpeaker {
    override val picture: ChatRowPicture get() = ChatRowPicture.Of(id, name, avatarPath)
  }

  data object Deleted : ChatSpeaker {
    override val picture: ChatRowPicture get() = ChatRowPicture.CharacterDeleted
  }
}

sealed interface ChatNote {
  data class KeysMissing(val connection: Connection) : ChatNote

  data class KeysUnreadable(val connection: Connection, val why: KeysBlocked) : ChatNote

  data object StorageFull : ChatNote

  data object Failed : ChatNote

  data object NotDeleted : ChatNote

  data class NotExported(val export: ExportState.NotSaved) : ChatNote
}

sealed interface LogCount {
  data class Known(val count: Int) : LogCount

  data object Unknown : LogCount
}

data class ChatPage(
  val chat: Chat,
  val speaker: ChatSpeaker,
  val connection: Connection?,
  val messages: List<ShownMessage>,
  val choices: ChoiceLists,
  val writing: Boolean,
  val backgroundRefused: Boolean,
  val logCount: LogCount,
) {
  val canGoOn: Boolean get() = speaker is ChatSpeaker.Of
  val name: String
    get() = when (speaker) {
      is ChatSpeaker.Of -> speaker.name
      ChatSpeaker.Deleted -> chat.title
    }
  val characterNameUnderTitle: String?
    get() = (speaker as? ChatSpeaker.Of)?.name?.takeIf { it != chat.title }
  val retryable: Uuid? get() = messages.lastOrNull()?.takeIf { canGoOn && it.look.retryable }?.id
}

private val MessageLook.retryable: Boolean
  get() = this is MessageLook.Failed || this is MessageLook.Unfinished

sealed interface ChatPageState {
  data object Loading : ChatPageState

  data object CouldNotLoad : ChatPageState

  data object Gone : ChatPageState

  data class Shown(override val page: ChatPage) : ChatPageState

  val page: ChatPage? get() = null
}

fun shownMessages(stored: List<ChatMessage>, live: LiveReply?): List<ShownMessage> {
  val shown = stored.filterNot { it.hidden }.map { message ->
    val reply = live?.takeIf { it.messageId == message.id }
    ShownMessage(
      message.id,
      byUser = message.role == MessageRole.User,
      text = if (reply is LiveReply.Writing) reply.arrived.text else message.shown.text,
      look = reply?.look() ?: message.shown.state.look(),
    )
  }
  val notStoredYet = live?.takeIf { reply -> stored.none { it.id == reply.messageId } }
  return if (notStoredYet == null) shown else shown + notStoredYet.shownAlone()
}

private fun LiveReply.shownAlone() =
  ShownMessage(messageId, byUser = false, text = if (this is LiveReply.Writing) arrived.text else "", look = look())

private fun LiveReply.look(): MessageLook = when (this) {
  is LiveReply.Writing -> MessageLook.Writing
  is LiveReply.Failed -> MessageLook.Failed(failure)
  is LiveReply.Unfinished -> MessageLook.Unfinished(why)
}

private fun SwipeState.look(): MessageLook = when (this) {
  SwipeState.Complete -> MessageLook.Complete
  SwipeState.Failed -> MessageLook.Failed(null)
  SwipeState.Unfinished -> MessageLook.Unfinished(null)
}
