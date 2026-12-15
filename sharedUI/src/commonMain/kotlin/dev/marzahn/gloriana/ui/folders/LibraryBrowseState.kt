package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlin.uuid.Uuid

data class LibraryBrowseState<Sort>(
  val filters: LibraryFilterState<Sort>,
  val folders: List<FolderRow> = emptyList(),
  val folderPath: List<Folder> = emptyList(),
  val totalItems: Int = 0,
  val hasAnyFolders: Boolean = false,
  val searchCount: Int = 0,
  val openFolderHasSubFolders: Boolean = false,
  val deleteFailedFolder: Folder? = null,
  val favouriteIds: Set<Uuid> = emptySet(),
) {
  val openFolder: Folder? get() = folderPath.lastOrNull()

  val isLibraryEmpty: Boolean
    get() = totalItems == 0 && !hasAnyFolders && !filters.isSearchingOrFiltering
}

fun <Sort> libraryBrowseState(
  kind: LibraryItemKind,
  folders: LibraryFolderController,
  folderRepository: FolderRepository,
  filters: LibraryFilterController<Sort>,
  totalItems: Flow<Int>,
  searchCount: Flow<Int>,
  favouriteIds: Flow<Set<Uuid>> = flowOf(emptySet()),
): Flow<LibraryBrowseState<Sort>> {
  val snapshot = combine(
    folders.openFolderId,
    folderRepository.folders(kind).catch { emit(emptyList()) },
    folderRepository.directItemCounts(kind).catch { emit(emptyMap()) },
    totalItems.catch { emit(0) },
    favouriteIds.catch { emit(emptySet()) },
    ::FolderSnapshot,
  )
  return combine(snapshot, filters.state, searchCount, folders.deleteFailed) { snap, filterState, count, failed ->
    val path = folderPathOf(snap.openFolderId, snap.allFolders)
    val effectiveId = path.lastOrNull()?.id
    val childCounts = snap.allFolders.groupingBy { it.parentId }.eachCount()
    LibraryBrowseState(
      filters = filterState,
      folders = childFolderRows(effectiveId, snap.allFolders, snap.directCounts),
      folderPath = path,
      totalItems = snap.totalItems,
      hasAnyFolders = snap.allFolders.isNotEmpty(),
      searchCount = count,
      openFolderHasSubFolders = effectiveId != null && (childCounts[effectiveId] ?: 0) > 0,
      deleteFailedFolder = failed,
      favouriteIds = snap.favouriteIds,
    )
  }
}

internal fun tagsFilterResultCount(
  isSearchingOrFiltering: Boolean,
  searchCount: Int,
  listedCount: Int,
): Int = if (isSearchingOrFiltering) searchCount else listedCount

private data class FolderSnapshot(
  val openFolderId: Uuid?,
  val allFolders: List<Folder>,
  val directCounts: Map<Uuid, Int>,
  val totalItems: Int,
  val favouriteIds: Set<Uuid>,
)
