package dev.marzahn.gloriana.logic.storage

import dev.marzahn.gloriana.logic.library.LibraryItemKind
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

internal interface TagLinkStore {
  fun observeTagNamesOf(kind: LibraryItemKind, itemId: Uuid): Flow<List<String>>

  suspend fun tagNamesOf(kind: LibraryItemKind, itemId: Uuid): List<String>

  suspend fun replaceForItem(kind: LibraryItemKind, itemId: Uuid, tagNames: List<String>)

  suspend fun inDeleteOfItem(kind: LibraryItemKind, itemId: Uuid)
}
