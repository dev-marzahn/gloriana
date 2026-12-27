package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatSummary
import dev.marzahn.gloriana.logic.chat.LatestText
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.search.ChatSearch
import dev.marzahn.gloriana.logic.search.ChatSearchHit
import dev.marzahn.gloriana.logic.search.ChatSearchQuery
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

interface ChatListSource {
  val chats: Flow<List<ChatSummary>>
  val characters: Flow<List<CharacterSummary>>
  val replies: Flow<Map<Uuid, LiveReply>>
  val finishedOrFailed: Flow<Uuid>

  suspend fun textBefore(chatId: Uuid, position: Long): LatestText?

  fun search(query: ChatSearchQuery): Flow<List<ChatSearchHit>>
}

class LibraryChatList(
  private val chatRepository: ChatRepository,
  characterRepository: CharacterRepository,
  replyWriter: ReplyWriter,
  private val chatSearch: ChatSearch,
) : ChatListSource {
  override val chats = chatRepository.chats()
  override val characters = characterRepository.characters()
  override val replies = replyWriter.replies
  override val finishedOrFailed = replyWriter.finishedOrFailed

  override suspend fun textBefore(chatId: Uuid, position: Long): LatestText? =
    chatRepository.textBefore(chatId, position)

  override fun search(query: ChatSearchQuery): Flow<List<ChatSearchHit>> = chatSearch.chats(query)
}
