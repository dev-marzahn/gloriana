package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.whenFound
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

data class LibraryFolders(
  val all: List<Folder> = emptyList(),
  val directItemCounts: Map<Uuid, Int> = emptyMap(),
  val totalItems: Int = 0,
)

class LibraryFolderReads(
  kind: LibraryItemKind,
  repository: FolderRepository,
  totalItems: Flow<Int>,
  scope: CoroutineScope,
) {
  private val reads = StoredReads.values<LibraryFolders>()

  private val stored: StateFlow<StoredValue<LibraryFolders>> = reads.follow(kind) {
    combine(repository.folders(kind), repository.directItemCounts(kind), totalItems, ::LibraryFolders)
  }.stateIn(scope, WhileCollected, StoredValue.Loading)

  val folders: Flow<LibraryFolders> = stored.map { (it as? StoredValue.Found)?.value ?: LibraryFolders() }

  fun <T> loadedWith(items: Flow<Listing<T>>): Flow<Listing<T>> =
    combine(items, stored) { listing, folders -> folders.whenFound { listing } }

  fun retry() = reads.retry()
}
