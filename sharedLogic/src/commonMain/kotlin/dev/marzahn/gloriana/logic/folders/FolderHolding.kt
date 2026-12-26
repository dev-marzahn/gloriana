package dev.marzahn.gloriana.logic.folders

import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import kotlin.uuid.Uuid

internal suspend fun GlorianaDatabase.folderHolding(kind: LibraryItemKind, folderId: Uuid?): Uuid? =
  folderId?.takeIf { folderDao().find(it)?.itemKind == kind }
