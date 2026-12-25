package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.logic.lorebook.ListedLorebook
import dev.marzahn.gloriana.logic.search.LorebookSort
import dev.marzahn.gloriana.ui.files.RowExportActions
import dev.marzahn.gloriana.ui.folders.LibraryBrowseActions
import dev.marzahn.gloriana.ui.lists.RowAction
import kotlin.uuid.Uuid

class LorebooksActions(
  val onCreate: () -> Unit = {},
  val onRetry: () -> Unit = {},
  val rows: LorebookRowActions = LorebookRowActions(),
  val browse: LibraryBrowseActions<LorebookSort> = LibraryBrowseActions(),
)

class LorebookRowActions(
  val onOpen: (Uuid) -> Unit = {},
  val onRow: (RowAction.Delete) -> Unit = {},
  val export: RowExportActions<ListedLorebook> = RowExportActions(),
  val onMove: (ListedLorebook) -> Unit = {},
)
