package dev.marzahn.gloriana.logic.connection

import dev.marzahn.gloriana.logic.connection.api.HostModel

const val FALLBACK_CONTEXT_SIZE = 16_384
const val LARGEST_REPLY_RESERVE = 4_096
private const val SMALL_CONTEXT_REPLY_DIVISOR = 4

val ConnectionFields.contextSize: Int
  get() = hostContextTokens ?: FALLBACK_CONTEXT_SIZE

val ConnectionFields.replyReserve: Int
  get() = minOf(LARGEST_REPLY_RESERVE, contextSize / SMALL_CONTEXT_REPLY_DIVISOR)

val ConnectionFields.promptBudget: Int
  get() = contextSize - replyReserve

fun hostContextTokensAfterModelChange(tokens: Int?, from: String, to: String): Int? =
  tokens.takeIf { from.trim() == to.trim() }

fun ConnectionFields.withModel(chosen: String): ConnectionFields =
  copy(model = chosen, hostContextTokens = hostContextTokensAfterModelChange(hostContextTokens, model, chosen))

fun List<HostModel>.listing(model: String): HostModel? = firstOrNull { it.id == model.trim() }

fun ConnectionFields.withContextSizeFrom(models: List<HostModel>): ConnectionFields =
  models.listing(model)?.let { copy(hostContextTokens = it.contextSize) } ?: this
