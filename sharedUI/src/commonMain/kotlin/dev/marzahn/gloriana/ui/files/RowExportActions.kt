package dev.marzahn.gloriana.ui.files

import kotlin.uuid.Uuid

class RowExportActions<Item>(
  val onExport: (Item) -> Unit = {},
  val onDismiss: (Uuid) -> Unit = {},
)
