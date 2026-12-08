package dev.marzahn.gloriana.ui.chats

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.DrawsBehindSystemBars
import dev.marzahn.gloriana.ui.navigation.SharedContainerRoute
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.uuid.Uuid

@Serializable
data object ChatsRoute : NavKey

@Serializable
class ChatRoute private constructor(
  val chatId: Uuid,
  @Transient internal val openingHeader: ChatHeaderPreview? = null,
) : DrawsBehindSystemBars, SharedContainerRoute {
  constructor(chatId: Uuid) : this(chatId, null)

  internal constructor(row: ChatRow) : this(row.id, ChatHeaderPreview(row.id, row.title, row.picture))

  override val sharedContainerKey: String get() = SharedItem.chat(chatId).containerKey

  override fun equals(other: Any?): Boolean = other is ChatRoute && chatId == other.chatId

  override fun hashCode(): Int = chatId.hashCode()

  override fun toString(): String = "ChatRoute(chatId=$chatId)"
}

fun ShellNavigator.pickChat(id: Uuid) = replaceTop(Destination.Chats, ChatRoute(id))

internal fun ShellNavigator.pickChat(row: ChatRow) = replaceTop(Destination.Chats, ChatRoute(row))

fun ShellNavigator.openChat(id: Uuid) {
  if (current != Destination.Chats) select(Destination.Chats)
  pickChat(id)
}

fun ShellNavigator.showChats() {
  if (current != Destination.Chats) select(Destination.Chats)
  returnToRoot(Destination.Chats)
}

fun ShellNavigator.shownChat(): Uuid? = stack(Destination.Chats).filterIsInstance<ChatRoute>().firstOrNull()?.chatId
