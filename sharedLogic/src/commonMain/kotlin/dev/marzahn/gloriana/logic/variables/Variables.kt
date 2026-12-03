package dev.marzahn.gloriana.logic.variables

data class Variables(val chat: Map<String, String>, val global: Map<String, String>) {
  companion object {
    val None = Variables(chat = emptyMap(), global = emptyMap())
  }
}

enum class VariableScope { Chat, Global }

sealed interface VariableWrite {
  data class Set(val value: String) : VariableWrite

  data object Removed : VariableWrite
}

sealed interface VariableChange {
  val scope: VariableScope
  val name: String

  data class Set(override val scope: VariableScope, override val name: String, val value: String) : VariableChange

  data class Add(override val scope: VariableScope, override val name: String, val value: String) : VariableChange

  data class Increment(override val scope: VariableScope, override val name: String) : VariableChange

  data class Decrement(override val scope: VariableScope, override val name: String) : VariableChange

  data class Remove(override val scope: VariableScope, override val name: String) : VariableChange
}

data class VariableWrites(
  val chat: Map<String, VariableWrite> = emptyMap(),
  val global: Map<String, VariableWrite> = emptyMap(),
)

enum class VariableWriteResult { Written, ChatGone, Failed }
