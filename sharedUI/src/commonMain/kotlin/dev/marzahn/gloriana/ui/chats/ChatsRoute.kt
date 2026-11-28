package dev.marzahn.gloriana.ui.chats

import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.replaceTop
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data object ChatsRoute : NavKey

@Serializable
data class ChatRoute(val chatId: String) : NavKey {
  constructor(id: Uuid) : this(id.toString())

  val uuid: Uuid get() = Uuid.parse(chatId)
}

fun ShellNavigator.pickChat(id: Uuid) = replaceTop(Destination.Chats, ChatRoute(id))

fun ShellNavigator.openChat(id: Uuid) {
  if (current != Destination.Chats) select(Destination.Chats)
  pickChat(id)
}

fun ShellNavigator.showChats() {
  if (current != Destination.Chats) select(Destination.Chats)
  returnToRoot(Destination.Chats)
}

fun ShellNavigator.shownChat(): Uuid? = stack(Destination.Chats).filterIsInstance<ChatRoute>().firstOrNull()?.uuid
