package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.connection.ConnectionRead
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.ConnectionTokenFactors
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import dev.marzahn.gloriana.logic.tokens.summed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlin.uuid.Uuid

internal data class TokenTarget(val model: String, val factor: TokenFactor) {
  companion object {
    val Fallback = TokenTarget("", TokenFactor.Neutral)
  }
}

internal class WindowTokenCounter(
  private val connections: ConnectionRepository,
  private val tokenFactors: ConnectionTokenFactors,
  private val tokens: TokenCounter,
) {
  fun observeTarget(connectionId: Uuid?): Flow<TokenTarget> = if (connectionId == null) {
    flowOf(TokenTarget.Fallback)
  } else {
    combine(connections.connection(connectionId), tokenFactors.observeFactor(connectionId)) { connection, factor ->
      if (connection == null) {
        TokenTarget.Fallback
      } else {
        TokenTarget(connection.fields.model, factor ?: TokenFactor.Neutral)
      }
    }.distinctUntilChanged()
  }

  suspend fun count(target: TokenTarget, counted: List<ChatMessage>): TokenCount {
    if (counted.isEmpty()) return TokenCount(0, CountKind.Exact)
    return counted.map { tokens.count(it.shown.text, target.model, target.factor) }.summed()
  }

  suspend fun count(chat: Chat, counted: List<ChatMessage>): TokenCount {
    if (counted.isEmpty()) return TokenCount(0, CountKind.Exact)
    val target = when (val read = chat.connectionId?.let { connections.read(it) }) {
      is ConnectionRead.Readable ->
        TokenTarget(read.connection.fields.model, tokenFactors.factor(read.connection.id) ?: TokenFactor.Neutral)
      null, ConnectionRead.Gone, ConnectionRead.Unreadable -> TokenTarget.Fallback
    }
    return count(target, counted)
  }
}
