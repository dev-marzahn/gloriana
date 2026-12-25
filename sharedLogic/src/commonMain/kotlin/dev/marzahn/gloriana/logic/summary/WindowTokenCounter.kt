package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.connection.RequestConnection
import dev.marzahn.gloriana.logic.connection.RequestConnectionRead
import dev.marzahn.gloriana.logic.connection.RequestConnections
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import dev.marzahn.gloriana.logic.tokens.summed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

internal data class TokenTarget(val model: String, val factor: TokenFactor) {
  companion object {
    val Fallback = TokenTarget("", TokenFactor.Neutral)

    fun of(chosen: RequestConnection): TokenTarget = TokenTarget(chosen.connection.fields.model, chosen.factor)
  }
}

internal class WindowTokenCounter(
  private val connections: RequestConnections,
  private val tokens: TokenCounter,
) {
  fun observeTarget(connectionId: Uuid?): Flow<TokenTarget> = if (connectionId == null) {
    flowOf(TokenTarget.Fallback)
  } else {
    connections.observe(connectionId).map { it?.let(TokenTarget::of) ?: TokenTarget.Fallback }.distinctUntilChanged()
  }

  suspend fun count(target: TokenTarget, counted: List<ChatMessage>): TokenCount {
    if (counted.isEmpty()) return TokenCount(0, CountKind.Exact)
    return counted.map { tokens.count(it.shown.text, target.model, target.factor) }.summed()
  }

  suspend fun count(chat: Chat, counted: List<ChatMessage>): TokenCount {
    if (counted.isEmpty()) return TokenCount(0, CountKind.Exact)
    val target = when (val read = chat.connectionId?.let { connections.read(it) }) {
      is RequestConnectionRead.Readable -> TokenTarget.of(read.chosen)
      null, RequestConnectionRead.Gone, RequestConnectionRead.Unreadable -> TokenTarget.Fallback
    }
    return count(target, counted)
  }
}
