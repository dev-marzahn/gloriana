package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.logic.folders.Folder
import kotlinx.coroutines.flow.Flow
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
  controller: LibraryFolderController,
  storedFolders: Flow<LibraryFolders>,
  filters: LibraryFilterController<Sort>,
  searchCount: Flow<Int>,
  favouriteIds: Flow<Set<Uuid>> = flowOf(emptySet()),
): Flow<LibraryBrowseState<Sort>> {
  val snapshot = combine(controller.openFolderId, storedFolders, favouriteIds, ::FolderSnapshot)
  return combine(snapshot, filters.state, searchCount, controller.deleteFailed) { snap, filterState, count, failed ->
    val allFolders = snap.folders.all
    val path = folderPathOf(snap.openFolderId, allFolders)
    val effectiveId = path.lastOrNull()?.id
    val childCounts = allFolders.groupingBy { it.parentId }.eachCount()
    LibraryBrowseState(
      filters = filterState,
      folders = childFolderRows(effectiveId, allFolders, snap.folders.directItemCounts),
      folderPath = path,
      totalItems = snap.folders.totalItems,
      hasAnyFolders = allFolders.isNotEmpty(),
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
  val folders: LibraryFolders,
  val favouriteIds: Set<Uuid>,
)
