package dev.marzahn.gloriana.logic.lorebook.storage

import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.lorebook.LorebookTimedState
import dev.marzahn.gloriana.logic.lorebook.TimedEffect
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.KEYS_PER_QUERY
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

private typealias EffectKey = Pair<Uuid, TimedEffect>

internal class TimedStateWrites(
  private val database: GlorianaDatabase,
  private val dao: LorebookTimedStateDao,
  private val chats: ChatLookup,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
) {
  suspend fun replace(chatId: Uuid, states: List<LorebookTimedState>): Boolean = database.writeTransaction {
    chats.exists(chatId).also { if (it) replaceOfStoredChat(chatId, states) }
  }

  private suspend fun replaceOfStoredChat(chatId: Uuid, states: List<LorebookTimedState>) {
    val now = clock.now()
    val previous = dao.of(chatId).associateBy { it.key }
    val next = ofStoredEntries(states).associateBy { it.key }
    val removed = previous.filterKeys { it !in next }.values.map { it.id }
    removed.chunked(KEYS_PER_QUERY).forEach { chunk ->
      dao.tombstone(chunk, now)
      dao.delete(chunk)
    }
    dao.upsert(
      next.mapNotNull { (key, state) ->
        val before = previous[key]
        if (before?.toState() == state) {
          null
        } else {
          LorebookTimedStateEntity(
            id = before?.id ?: ids.newId(),
            chatId = chatId,
            entryId = state.entryId,
            effect = state.effect,
            start = state.start,
            end = state.end,
            protected = state.protected,
            updatedAt = clock.updatedAt(before?.updatedAt, now),
          )
        }
      },
    )
  }

  private suspend fun ofStoredEntries(states: List<LorebookTimedState>): List<LorebookTimedState> {
    val stored = states.map { it.entryId }.distinct().chunked(KEYS_PER_QUERY).flatMapTo(HashSet()) {
      dao.storedEntryIds(it)
    }
    return states.filter { it.entryId in stored }
  }
}

private val LorebookTimedStateEntity.key: EffectKey get() = entryId to effect

private val LorebookTimedState.key: EffectKey get() = entryId to effect
