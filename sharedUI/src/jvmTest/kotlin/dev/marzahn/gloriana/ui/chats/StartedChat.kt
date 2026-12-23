package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.logic.testing.HANG_LIMIT
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.StubModelServer
import dev.marzahn.gloriana.ui.testing.importedCharacter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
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

internal suspend fun LiveLibrary.startedChatWithASnippet(server: StubModelServer): Uuid {
  created("Stub", baseUrl = server.baseUrl)
  koin.get<SummarySettingsStore>().save(SummarySettings(verbatimMessages = 2, snippetMessages = 1))
  val chatId = startedChat()
  val replies = koin.get<ReplyWriter>()
  replies.send(chatId, "First message")
  withTimeout(HANG_LIMIT) { replies.replies.first { it[chatId] !is LiveReply.Writing } }
  withTimeout(HANG_LIMIT) { koin.get<SnippetRepository>().observeSnippets(chatId).first { it.isNotEmpty() } }
  return chatId
}
