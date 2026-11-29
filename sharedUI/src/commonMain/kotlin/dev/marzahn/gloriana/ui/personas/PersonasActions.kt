package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.ui.lists.RowAction
import kotlin.uuid.Uuid

class PersonasActions(
  val onCreate: () -> Unit = {},
  val onOpen: (Uuid) -> Unit = {},
  val onRetry: () -> Unit = {},
  val onRow: (RowAction) -> Unit = {},
)
