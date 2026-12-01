package dev.marzahn.gloriana.logic.lorebook

enum class EntryTrigger(internal val stored: String) {
  Normal("normal"),
  Swipe("swipe"),
  Continue("continue"),
  Impersonate("impersonate"),
  Regenerate("regenerate"),
  Quiet("quiet"),
}

private fun triggerStoredAs(stored: String): EntryTrigger? = EntryTrigger.entries.firstOrNull { it.stored == stored }

val LorebookEntryFields.pickedTriggers: Set<EntryTrigger>
  get() = triggers.mapNotNullTo(mutableSetOf(), ::triggerStoredAs)

fun LorebookEntryFields.sentOn(trigger: EntryTrigger): Boolean = triggers.isEmpty() || trigger in pickedTriggers

fun LorebookEntryFields.withTriggers(picked: Set<EntryTrigger>): LorebookEntryFields {
  val kept = triggers.filter { stored -> triggerStoredAs(stored)?.let { it in picked } ?: true }
  val added = EntryTrigger.entries.filter { it in picked }.map { it.stored }.filter { it !in kept }
  return copy(triggers = kept + added)
}
