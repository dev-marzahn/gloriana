package dev.marzahn.gloriana.ui.lorebooks.entry

import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields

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
  val ScanDepth = EntryField({ scanDepth }) { copy(scanDepth = it) }
  val DelayUntilRecursion = EntryField({ delayUntilRecursion }) { copy(delayUntilRecursion = it) }
  val Weight = EntryField({ groupWeight }) { copy(groupWeight = it) }
  val Sticky = EntryField({ sticky }) { copy(sticky = it) }
  val Cooldown = EntryField({ cooldown }) { copy(cooldown = it) }
  val Delay = EntryField({ delay }) { copy(delay = it) }
}

internal val LorebookEntryFields.groups: List<String>
  get() = group.split(GROUP_SEPARATOR).map(String::trim).filter(String::isNotEmpty)

internal fun LorebookEntryFields.withGroups(groups: List<String>): LorebookEntryFields =
  copy(group = groups.joinToString(GROUP_SEPARATOR))
