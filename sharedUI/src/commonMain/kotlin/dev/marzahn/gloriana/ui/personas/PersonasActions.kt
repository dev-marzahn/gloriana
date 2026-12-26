package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.ui.folders.LibraryBrowseActions
import dev.marzahn.gloriana.ui.lists.RowAction
import kotlin.uuid.Uuid

class PersonasActions(
  val browse: LibraryBrowseActions<PersonaSort>,
  val onCreate: () -> Unit = {},
  val onOpen: (Uuid) -> Unit = {},
  val onRetry: () -> Unit = {},
  val onRow: (RowAction) -> Unit = {},
  val onMovePersona: (PersonaItem) -> Unit = {},
)
