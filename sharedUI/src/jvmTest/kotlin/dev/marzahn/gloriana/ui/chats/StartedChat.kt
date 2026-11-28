package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlin.test.assertIs
import kotlin.uuid.Uuid

internal const val UNREACHABLE = "http://127.0.0.1:9/v1"

internal suspend fun LiveLibrary.startedChat(connected: Boolean = true): Uuid {
  val connection = connections().firstOrNull() ?: created("Local", baseUrl = UNREACHABLE)
  val chats = koin.get<ChatRepository>()
  val defaults = chats.newChatDefaults()
  val chat = NewChat(
    importedCharacter("Ada"),
    checkNotNull(defaults.personaId),
    checkNotNull(defaults.presetId),
    connection.id.takeIf { connected },
  )
  return assertIs<StartChatResult.Started>(chats.start(chat)).chatId
}
