package dev.marzahn.gloriana.logic.variables

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.variables.storage.VariableDao
import dev.marzahn.gloriana.logic.variables.storage.VariableRowWrites
import dev.marzahn.gloriana.logic.variables.storage.byName
import dev.marzahn.gloriana.logic.variables.storage.inChat
import kotlin.uuid.Uuid

class VariableRepository internal constructor(
  private val dao: VariableDao,
  private val writes: VariableRowWrites,
) {
  suspend fun chat(chatId: Uuid): Map<String, String> = dao.chat(chatId).byName()

  suspend fun global(): Map<String, String> = dao.global().byName()

  suspend fun inChat(chatId: Uuid): Variables = dao.inChat(chatId)

  suspend fun write(chatId: Uuid, writes: VariableWrites): VariableWriteResult =
    failingAs(VariableWriteResult.Failed) {
      if (this.writes.write(chatId, writes)) VariableWriteResult.Written else VariableWriteResult.ChatGone
    }
}
