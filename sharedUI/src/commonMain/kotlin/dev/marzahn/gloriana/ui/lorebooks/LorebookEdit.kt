package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.SameValue
import kotlin.uuid.Uuid

data class LorebookCopy(val lorebook: Lorebook, val tags: List<String> = emptyList()) {
  companion object {
    val Same = SameValue<LorebookCopy> { one, other -> one.asSaved() == other.asSaved() }
  }
}

private fun LorebookCopy.asSaved(): LorebookCopy = copy(
  tags = tags.map(String::trim).filter(String::isNotEmpty),
)

sealed interface LorebookEdit : DraftEdit<LorebookCopy> {
  data class SetName(val text: String) : LorebookEdit {
    override fun applied(to: LorebookCopy) = to.copy(lorebook = to.lorebook.copy(name = text))

    override fun replaces(earlier: DraftEdit<LorebookCopy>) = earlier is SetName
  }

  data class SetGlobal(val on: Boolean) : LorebookEdit {
    override fun applied(to: LorebookCopy) = to.copy(lorebook = to.lorebook.copy(global = on))
  }

  data class SetTags(val tags: List<String>) : LorebookEdit {
    override fun applied(to: LorebookCopy) = to.copy(tags = tags)
  }

  data class SetEntryOn(val entryId: Uuid, val on: Boolean) : LorebookEdit {
    override fun applied(to: LorebookCopy) =
      to.copy(lorebook = to.lorebook.withEntry(entryId) { it.copy(disabled = !on) })
  }

  data class SetEntry(val entryId: Uuid, val fields: LorebookEntryFields) : LorebookEdit {
    override fun applied(to: LorebookCopy) = to.copy(lorebook = to.lorebook.withEntry(entryId) { fields })

    override fun replaces(earlier: DraftEdit<LorebookCopy>) = earlier is SetEntry && earlier.entryId == entryId
  }

  data class AddEntry(val entryId: Uuid) : LorebookEdit {
    override fun applied(to: LorebookCopy) = if (to.lorebook.entries.any { it.id == entryId }) {
      to
    } else {
      val added = to.lorebook.entries + LorebookEntry(entryId, LorebookEntryFields())
      to.copy(lorebook = to.lorebook.copy(entries = added))
    }
  }

  data class DeleteEntry(val entryId: Uuid) : LorebookEdit {
    override fun applied(to: LorebookCopy) =
      to.copy(lorebook = to.lorebook.copy(entries = to.lorebook.entries.filterNot { it.id == entryId }))
  }
}

private fun Lorebook.withEntry(id: Uuid, change: (LorebookEntryFields) -> LorebookEntryFields) =
  copy(entries = entries.map { entry -> if (entry.id == id) entry.copy(fields = change(entry.fields)) else entry })

val Lorebook.entriesInSendOrder: List<LorebookEntry>
  get() = entries.sortedWith(compareBy({ it.fields.position }, { it.fields.order }))

val Lorebook.entriesOn: Int get() = entries.count { !it.fields.disabled }
