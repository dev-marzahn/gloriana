package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.debug.FaultPoint

enum class LorebookWritePoint : FaultPoint {
  RowWritten,
  EntriesRemoved,
  DeleteChildrenRemoved,
  ;

  override val key: String
    get() = "lorebooks.$name"
}
