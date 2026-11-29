package dev.marzahn.gloriana.logic.connection

const val FALLBACK_CONTEXT_SIZE = 16_384
const val LARGEST_REPLY_RESERVE = 4_096
private const val SMALL_CONTEXT_REPLY_DIVISOR = 4

data class HostContextSize(val model: String, val tokens: Int)

val ConnectionFields.contextSize: Int
  get() = hostContextSize?.takeIf { it.model == model.trim() }?.tokens ?: FALLBACK_CONTEXT_SIZE

val ConnectionFields.replyReserve: Int
  get() = minOf(LARGEST_REPLY_RESERVE, contextSize / SMALL_CONTEXT_REPLY_DIVISOR)

val ConnectionFields.promptBudget: Int
  get() = contextSize - replyReserve

fun ConnectionFields.withContextSizeFrom(models: List<HostModel>): ConnectionFields {
  val chosen = model.trim()
  val listed = models.firstOrNull { it.id == chosen } ?: return this
  return copy(hostContextSize = listed.contextSize?.let { HostContextSize(chosen, it) })
}
