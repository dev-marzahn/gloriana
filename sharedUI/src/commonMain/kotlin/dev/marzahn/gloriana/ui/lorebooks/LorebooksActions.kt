package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.logic.lorebook.ListedLorebook
import dev.marzahn.gloriana.ui.lists.RowAction
import kotlin.uuid.Uuid

class LorebooksActions(
  val onCreate: () -> Unit = {},
  val onOpen: (Uuid) -> Unit = {},
  val onRetry: () -> Unit = {},
  val onRow: (RowAction.Delete) -> Unit = {},
  val onExport: (ListedLorebook) -> Unit = {},
  val onDismissExport: (Uuid) -> Unit = {},
)
