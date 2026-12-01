package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.ui.state.DraftEdit
import kotlin.uuid.Uuid

sealed interface LorebookEdit : DraftEdit<Lorebook> {
  data class SetName(val text: String) : LorebookEdit {
    override fun applied(to: Lorebook) = to.copy(name = text)

    override fun replaces(earlier: DraftEdit<Lorebook>) = earlier is SetName
  }

  data class SetGlobal(val on: Boolean) : LorebookEdit {
    override fun applied(to: Lorebook) = to.copy(global = on)
  }

  data class SetEntryOn(val entryId: Uuid, val on: Boolean) : LorebookEdit {
    override fun applied(to: Lorebook) = to.withEntry(entryId) { it.copy(disabled = !on) }
  }

  data class SetEntry(val entryId: Uuid, val fields: LorebookEntryFields) : LorebookEdit {
    override fun applied(to: Lorebook) = to.withEntry(entryId) { fields }

    override fun replaces(earlier: DraftEdit<Lorebook>) = earlier is SetEntry && earlier.entryId == entryId
  }

  data class AddEntry(val entryId: Uuid) : LorebookEdit {
    override fun applied(to: Lorebook) = if (to.entries.any { it.id == entryId }) {
      to
    } else {
      to.copy(entries = to.entries + LorebookEntry(entryId, LorebookEntryFields()))
    }
  }

  data class DeleteEntry(val entryId: Uuid) : LorebookEdit {
    override fun applied(to: Lorebook) = to.copy(entries = to.entries.filterNot { it.id == entryId })
  }
}

private fun Lorebook.withEntry(id: Uuid, change: (LorebookEntryFields) -> LorebookEntryFields) =
  copy(entries = entries.map { entry -> if (entry.id == id) entry.copy(fields = change(entry.fields)) else entry })

val Lorebook.entriesInSendOrder: List<LorebookEntry>
  get() = entries.sortedWith(compareBy({ it.fields.position }, { it.fields.order }))

val Lorebook.entriesOn: Int get() = entries.count { !it.fields.disabled }
