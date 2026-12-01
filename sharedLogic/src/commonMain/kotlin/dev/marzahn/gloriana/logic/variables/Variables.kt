package dev.marzahn.gloriana.logic.variables

sealed interface VariableWrite {
  data class Set(val value: String) : VariableWrite

  data object Removed : VariableWrite
}

data class VariableWrites(
  val chat: Map<String, VariableWrite> = emptyMap(),
  val global: Map<String, VariableWrite> = emptyMap(),
)

enum class VariableWriteResult { Written, ChatGone, Failed }
