package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookTimedStateDao
import dev.marzahn.gloriana.logic.lorebook.storage.TimedStateWrites
import kotlin.uuid.Uuid

class LorebookTimedStates internal constructor(
  private val dao: LorebookTimedStateDao,
  private val writes: TimedStateWrites,
) {
  suspend fun of(chatId: Uuid): List<LorebookTimedState> = dao.of(chatId).map { it.toState() }

  suspend fun replace(chatId: Uuid, states: List<LorebookTimedState>): TimedStateReplaceResult =
    failingAs(TimedStateReplaceResult.Failed) {
      if (writes.replace(chatId, states)) TimedStateReplaceResult.Replaced else TimedStateReplaceResult.ChatGone
    }
}
