package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.lorebook.LorebookTimedState
import dev.marzahn.gloriana.logic.lorebook.storage.TimedStateWrites
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.writeTransaction
import dev.marzahn.gloriana.logic.variables.VariableChange
import dev.marzahn.gloriana.logic.variables.storage.VariableRowWrites
import kotlin.uuid.Uuid

sealed interface TimedStateWrite {
  data object Unchanged : TimedStateWrite

  data class Replaced(val states: List<LorebookTimedState>) : TimedStateWrite
}

data class AssemblyWrites(
  val variables: List<VariableChange> = emptyList(),
  val timedState: TimedStateWrite = TimedStateWrite.Unchanged,
) {
  companion object {
    val None = AssemblyWrites()
  }
}

internal class AssemblyWritesCommit(
  private val database: GlorianaDatabase,
  private val variables: VariableRowWrites,
  private val timedStates: TimedStateWrites,
) {
  suspend fun commit(chatId: Uuid, writes: AssemblyWrites) = database.writeTransaction {
    variables.replay(chatId, writes.variables)
    when (val timedState = writes.timedState) {
      TimedStateWrite.Unchanged -> Unit
      is TimedStateWrite.Replaced -> timedStates.replace(chatId, timedState.states)
    }
  }
}
