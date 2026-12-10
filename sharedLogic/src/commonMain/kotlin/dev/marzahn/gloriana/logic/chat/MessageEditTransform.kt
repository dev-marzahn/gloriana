package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.contextlog.FailedRegexScript
import dev.marzahn.gloriana.logic.contextlog.RewrittenByRegex
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

private data class RecordedMessageErrors(
  val chatId: Uuid,
  val errors: List<FailedRegexScript>,
)

class MessageRegexErrors {
  private val entries = MutableStateFlow<Map<Uuid, RecordedMessageErrors>>(emptyMap())

  val all: Flow<Map<Uuid, List<FailedRegexScript>>> =
    entries.map { map -> map.mapValues { (_, recorded) -> recorded.errors } }.distinctUntilChanged()

  fun errorsFor(messageId: Uuid): Flow<List<FailedRegexScript>> =
    entries.map { it[messageId]?.errors.orEmpty() }.distinctUntilChanged()

  internal fun record(chatId: Uuid, messageId: Uuid, errors: List<FailedRegexScript>) = entries.update { current ->
    if (errors.isEmpty()) current - messageId else current + (messageId to RecordedMessageErrors(chatId, errors))
  }

  internal fun clear(messageIds: Collection<Uuid>) = entries.update { current -> current - messageIds.toSet() }

  internal fun clearChat(chatId: Uuid) = entries.update { current ->
    current.filterValues { it.chatId != chatId }
  }
}

data class EditTransformResult(
  val text: String,
  val errors: List<FailedRegexScript> = emptyList(),
)

fun interface MessageEditTransform {
  suspend fun transform(chatId: Uuid, role: MessageRole, depth: Int?, text: String): EditTransformResult

  companion object {
    val Identity = MessageEditTransform { _, _, _, text -> EditTransformResult(text) }
  }
}

data class ReceiveTransformResult(
  val reply: ReplyText,
  val rewrittenBy: List<RewrittenByRegex> = emptyList(),
  val errors: List<FailedRegexScript> = emptyList(),
)

fun interface MessageReceiveTransform {
  suspend fun transformReply(chatId: Uuid, prefix: ReplyText, added: ReplyText): ReceiveTransformResult

  companion object {
    val Identity = MessageReceiveTransform { _, prefix, added -> ReceiveTransformResult(prefix + added) }
  }
}
