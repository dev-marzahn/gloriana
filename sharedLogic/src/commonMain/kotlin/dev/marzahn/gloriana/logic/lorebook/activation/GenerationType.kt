package dev.marzahn.gloriana.logic.lorebook.activation

import dev.marzahn.gloriana.logic.lorebook.EntryTrigger

enum class GenerationType(internal val trigger: EntryTrigger) {
  Normal(EntryTrigger.Normal),
  Swipe(EntryTrigger.Swipe),
  Continue(EntryTrigger.Continue),
  Impersonate(EntryTrigger.Impersonate),
}
