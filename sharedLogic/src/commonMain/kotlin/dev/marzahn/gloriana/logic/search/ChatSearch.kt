package dev.marzahn.gloriana.logic.search

import dev.marzahn.gloriana.logic.chat.observeChatSummaries
import dev.marzahn.gloriana.logic.search.storage.CHAT_MATCH_TABLES
import dev.marzahn.gloriana.logic.search.storage.SearchDao
import dev.marzahn.gloriana.logic.search.storage.buildChatSearchQuery
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest

@OptIn(ExperimentalCoroutinesApi::class)
class ChatSearch internal constructor(
  private val database: GlorianaDatabase,
  private val dao: SearchDao,
) {
  fun chats(query: ChatSearchQuery): Flow<List<ChatSearchHit>> =
    combine(
      database.observeChatSummaries(),
      database.invalidationTracker.createFlow(tables = CHAT_MATCH_TABLES, emitInitialState = true)
        .mapLatest { dao.chatMatches(buildChatSearchQuery(query)) },
    ) { summaries, matches ->
      val matchById = matches.associateBy { it.id }
      summaries.mapNotNull { summary ->
        matchById[summary.id]?.let { match ->
          ChatSearchHit(
            chat = summary,
            matchedCharacterName = match.matchedCharacterName,
            matchedSummaryText = match.matchedSummaryText,
          )
        }
      }
    }
}
