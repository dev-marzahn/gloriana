package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatSummary
import dev.marzahn.gloriana.logic.chat.LatestText
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

interface ChatListSource {
  val chats: Flow<List<ChatSummary>>
  val characters: Flow<List<CharacterSummary>>
  val replies: Flow<Map<Uuid, LiveReply>>

  suspend fun textBefore(chatId: Uuid, position: Long): LatestText?
}

class LibraryChatList(
  private val chatRepository: ChatRepository,
  characterRepository: CharacterRepository,
  replyWriter: ReplyWriter,
) : ChatListSource {
  override val chats = chatRepository.chats()
  override val characters = characterRepository.characters()
  override val replies = replyWriter.replies

  override suspend fun textBefore(chatId: Uuid, position: Long): LatestText? =
    chatRepository.textBefore(chatId, position)
}
