package dev.marzahn.gloriana.logic.contextlog

import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.promptBudget
import dev.marzahn.gloriana.logic.tokens.TokenCount
import io.ktor.http.Url
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val LATEST_MESSAGE_CHARACTERS = 200

internal class LatestMessage(val text: String, val by: MessageRole)

internal class RequestHeader(
  private val chatId: Uuid,
  private val sentAt: Instant,
  private val connection: ConnectionFields,
) {
  val host: String = hostOf(connection.baseUrl)
  val budget: Int = connection.promptBudget

  fun summary(
    id: Uuid,
    kind: RequestKind,
    total: TokenCount,
    latestMessage: LatestMessage? = null,
    writesAs: String? = null,
  ) = ContextLogSummary(
    id = id,
    chatId = chatId,
    sentAt = sentAt,
    kind = kind,
    failure = null,
    model = connection.model,
    total = total,
    latestMessage = latestMessage?.text?.take(LATEST_MESSAGE_CHARACTERS),
    latestMessageBy = latestMessage?.by,
    writesAs = writesAs,
  )
}

private fun hostOf(baseUrl: String): String = try {
  Url(baseUrl).host
} catch (_: IllegalArgumentException) {
  baseUrl
}
