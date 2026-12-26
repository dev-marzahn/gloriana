package dev.marzahn.gloriana.logic.lorebook.activation

import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookTimedState
import dev.marzahn.gloriana.logic.lorebook.TimedEffect
import dev.marzahn.gloriana.logic.prompt.TimedStateWrite
import kotlin.uuid.Uuid

private data class TimedKey(val entryId: Uuid, val effect: TimedEffect)

private val LorebookTimedState.key: TimedKey get() = TimedKey(entryId, effect)

private fun LorebookEntryFields.turnsOf(effect: TimedEffect): Int? = when (effect) {
  TimedEffect.Sticky -> sticky
  TimedEffect.Cooldown -> cooldown
}?.takeIf { it != 0 }

internal class TimedEffects(
  private val stored: List<LorebookTimedState>,
  private val entries: Map<Uuid, LorebookEntryFields>,
  private val chatLength: Int,
) {
  private val states = LinkedHashMap(stored.associateBy { it.key })
  private val running = mutableSetOf<TimedKey>()
  private val delayed = entries.filterValues { fields -> fields.delay?.let { chatLength < it } == true }.keys

  init {
    TimedEffect.entries.forEach { effect -> states.values.filter { it.effect == effect }.forEach(::checked) }
  }

  fun isSticky(entryId: Uuid): Boolean = TimedKey(entryId, TimedEffect.Sticky) in running

  fun onCooldown(entryId: Uuid): Boolean = TimedKey(entryId, TimedEffect.Cooldown) in running

  fun isDelayed(entryId: Uuid): Boolean = entryId in delayed

  fun writesAfter(activated: List<LorebookEntry>): TimedStateWrite {
    activated.forEach { entry -> TimedEffect.entries.forEach { effect -> startIfIdle(entry, effect) } }
    val after = states.values.toList()
    return if (after.toSet() == stored.toSet()) TimedStateWrite.Unchanged else TimedStateWrite.Replaced(after)
  }

  private fun startIfIdle(entry: LorebookEntry, effect: TimedEffect) {
    val turns = entry.fields.turnsOf(effect) ?: return
    val key = TimedKey(entry.id, effect)
    if (key !in states) states[key] = started(entry.id, effect, turns, protected = false)
  }

  private fun checked(state: LorebookTimedState) {
    val fields = entries[state.entryId]
    val ended = chatLength >= state.end
    when {
      chatLength <= state.start && !state.protected -> states.remove(state.key)
      fields == null -> if (ended) states.remove(state.key)
      fields.turnsOf(state.effect) == null -> states.remove(state.key)
      ended -> ended(state, fields)
      else -> running += state.key
    }
  }

  private fun ended(state: LorebookTimedState, fields: LorebookEntryFields) {
    states.remove(state.key)
    if (state.effect != TimedEffect.Sticky) return
    fields.turnsOf(TimedEffect.Cooldown)?.let { turns ->
      val cooldown = started(state.entryId, TimedEffect.Cooldown, turns, protected = true)
      states[cooldown.key] = cooldown
      running += cooldown.key
    }
  }

  private fun started(entryId: Uuid, effect: TimedEffect, turns: Int, protected: Boolean) =
    LorebookTimedState(entryId, effect, chatLength, chatLength + turns, protected)
}
