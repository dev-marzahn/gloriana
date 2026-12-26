package dev.marzahn.gloriana.ui.lorebooks.entry

import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.ui.state.ListChange
import dev.marzahn.gloriana.ui.state.changedBy
import kotlin.uuid.Uuid

private const val GROUP_SEPARATOR = ","

internal class EntryField<T>(
  private val read: LorebookEntryFields.() -> T,
  private val write: LorebookEntryFields.(T) -> LorebookEntryFields,
) {
  fun of(fields: LorebookEntryFields): T = fields.read()

  fun set(fields: LorebookEntryFields, value: T): LorebookEntryFields = fields.write(value)
}

internal object EntryNumberFields {
  val Depth = EntryField({ depth }) { copy(depth = it) }
  val Order = EntryField({ order }) { copy(order = it) }
  val Chance = EntryField({ probability }) { copy(probability = it) }
  val ScanDepth = EntryField({ scanDepth }) { copy(scanDepth = it) }
  val DelayUntilRecursion = EntryField({ delayUntilRecursion }) { copy(delayUntilRecursion = it) }
  val Weight = EntryField({ groupWeight }) { copy(groupWeight = it) }
  val Sticky = EntryField({ sticky }) { copy(sticky = it) }
  val Cooldown = EntryField({ cooldown }) { copy(cooldown = it) }
  val Delay = EntryField({ delay }) { copy(delay = it) }
}

internal val LorebookEntryFields.groups: List<String>
  get() = group.split(GROUP_SEPARATOR).map(String::trim).filter(String::isNotEmpty)

internal fun LorebookEntryFields.changingGroups(change: ListChange<String>): LorebookEntryFields =
  groups.changedBy(change)?.let { copy(group = it.joinToString(GROUP_SEPARATOR)) } ?: this

internal fun LorebookEntryFields.changingFilterTags(change: ListChange<String>): LorebookEntryFields =
  characterFilter.tags.changedBy(change)?.let { copy(characterFilter = characterFilter.withTags(it)) } ?: this

internal fun LorebookEntryFields.changingFilterCharacters(change: ListChange<Uuid>): LorebookEntryFields =
  characterFilter.characterIds.changedBy(change)
    ?.let { copy(characterFilter = characterFilter.withCharacters(it)) }
    ?: this

internal fun <T> Set<T>.with(value: T, included: Boolean): Set<T> = if (included) this + value else this - value
