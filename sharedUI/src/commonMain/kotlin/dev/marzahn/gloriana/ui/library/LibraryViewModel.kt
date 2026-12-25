package dev.marzahn.gloriana.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.BulkImportState
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceKind
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.importing.reportOrNull
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.search.CharacterSearchQuery
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.logic.settings.LibrarySorts
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.bulkimport.BulkImportCoordinator
import dev.marzahn.gloriana.ui.bulkimport.BulkImportOrigin
import dev.marzahn.gloriana.ui.bulkimport.BulkVisibilitySurface
import dev.marzahn.gloriana.ui.characters.CharacterImports
import dev.marzahn.gloriana.ui.characters.ImportState
import dev.marzahn.gloriana.ui.folders.HasLorebookFilter
import dev.marzahn.gloriana.ui.folders.LibraryFilterController
import dev.marzahn.gloriana.ui.folders.LibraryFilterState
import dev.marzahn.gloriana.ui.folders.LibraryOrganiser
import dev.marzahn.gloriana.ui.folders.folderPathOf
import dev.marzahn.gloriana.ui.folders.tagsFilterResultCount
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

data class CharacterTile(
  val id: Uuid,
  val name: String,
  val avatarPath: String?,
  val favourite: Boolean = false,
)

data class FolderTileItem(
  val folder: Folder,
  val directItemCount: Int,
  val directFolderCount: Int,
)

data class BulkRunningTile(
  val sourceName: String,
  val sourceKind: BulkSourceKind,
  val reading: Boolean,
  val done: Int,
  val total: Int,
)

sealed interface BulkLibraryNote {
  data class Completed(
    val sourceName: String,
    val imported: Int,
    val skipped: Int,
    val failed: Int,
  ) : BulkLibraryNote

  data class Failed(val sourceName: String) : BulkLibraryNote
}

data class BulkLibraryState(
  val origin: BulkImportOrigin = BulkImportOrigin.Library,
  val runningTile: BulkRunningTile? = null,
  val note: BulkLibraryNote? = null,
  val question: AlreadyInLibrary? = null,
) {
  val hasContent: Boolean get() = runningTile != null || note != null || question != null
}

sealed interface BulkLibraryAction {
  data class Answer(val answer: AlreadyInLibraryAnswer) : BulkLibraryAction

  data object DismissNote : BulkLibraryAction

  data class Shown(val shown: Boolean) : BulkLibraryAction
}

sealed interface LibraryState {
  data object Loading : LibraryState

  data object CouldNotLoad : LibraryState

  data object Empty : LibraryState

  data class Shown(
    val tiles: List<CharacterTile>,
    val imports: ImportState,
    val importRefused: Boolean = false,
    val otherImportRunning: Boolean,
    val folders: List<FolderTileItem> = emptyList(),
    val folderPath: List<Folder> = emptyList(),
    val totalCharacters: Int = tiles.size,
    val filters: LibraryFilterState<CharacterSort> = LibraryFilterState(CharacterSort.NewestFirst),
    val searchCount: Int = tiles.size,
    val tagsResultCount: Int = tiles.size,
    val openFolderHasSubFolders: Boolean = false,
    val deleteFailedFolder: Folder? = null,
    val bulk: BulkLibraryState = BulkLibraryState(),
  ) : LibraryState {
    val openFolder: Folder? get() = folderPath.lastOrNull()
  }
}

sealed interface PreviewRead {
  data class Shown(val preview: CharacterPreview) : PreviewRead

  data object Unreadable : PreviewRead
}

internal sealed interface BrowseListing {
  data object Loading : BrowseListing

  data object Failed : BrowseListing

  data class Loaded(
    val tiles: List<CharacterTile>,
    val totalCharacters: Int,
    val allFolders: List<Folder>,
    val directItemCounts: Map<Uuid, Int>,
  ) : BrowseListing {
    fun shown(
      folderId: Uuid?,
      filters: LibraryFilterState<CharacterSort>,
      matchCount: Int,
      status: ImportAndFolderStatus,
    ): LibraryState {
      val libraryIsEmpty = totalCharacters == 0 && allFolders.isEmpty()
      if (libraryIsEmpty && !status.hasNews && !filters.isSearchingOrFiltering) return LibraryState.Empty
      val path = folderPathOf(folderId, allFolders)
      val openFolderId = path.lastOrNull()?.id
      val folderCounts = allFolders.groupingBy { it.parentId }.eachCount()
      return LibraryState.Shown(
        tiles = tiles,
        imports = status.imports,
        importRefused = status.refused,
        otherImportRunning = status.otherRunning,
        folders = allFolders.filter { it.parentId == openFolderId }.map { folder ->
          FolderTileItem(
            folder = folder,
            directItemCount = directItemCounts[folder.id] ?: 0,
            directFolderCount = folderCounts[folder.id] ?: 0,
          )
        },
        folderPath = path,
        totalCharacters = totalCharacters,
        filters = filters,
        searchCount = matchCount,
        tagsResultCount = tagsFilterResultCount(filters.isSearchingOrFiltering, matchCount, tiles.size),
        openFolderHasSubFolders = openFolderId != null && openFolderId in folderCounts,
        deleteFailedFolder = status.deleteFailed,
        bulk = status.bulk,
      )
    }
  }
}

class LibraryViewModel(
  private val reads: CharacterLibraryReads,
  organiser: LibraryOrganiser,
  sorts: LibrarySorts,
  private val imports: CharacterImports,
  private val bulkImports: BulkImportCoordinator,
) : ViewModel() {
  val folders = organiser.folderController(LibraryItemKind.Character, viewModelScope)
  val filters = LibraryFilterController(
    sort = sorts.sorts.map { it.characters }.distinctUntilChanged(),
    onSetSort = sorts::setCharacterSort,
    lorebookFilter = HasLorebookFilter(),
  )

  private val searchQuery = filters.searchQuery(folders.openFolderId) { filter, folderId ->
    CharacterSearchQuery(
      text = filter.searchText,
      includeTagIds = filter.includeTagIds,
      excludeTagIds = filter.excludeTagIds,
      folderId = folderId,
      favouritesOnly = filter.favouritesOnly,
      hasLorebook = filter.hasLorebook == true,
      sort = filter.sort,
    )
  }
  private val favouriteReads = organiser.favouriteReads(FavouriteKind.Character, viewModelScope)

  val searches = reads.searches(searchQuery, favouriteReads.ids, viewModelScope)

  val characterTags: StateFlow<List<TagWithCount>> =
    organiser.tagsOnItems(LibraryItemKind.Character, viewModelScope)

  private val bulkState: Flow<BulkLibraryState> = combine(
    bulkImports.state,
    bulkImports.origin,
    bulkImports.libraryNoteDismissed,
    bulkImports.visibleSurfaces,
    ::bulkLibraryState,
  )

  private val importTuple = combine(
    imports.state,
    imports.backgroundRefused,
    imports.otherImportRunning,
    folders.deleteFailed,
    bulkState,
    ::ImportAndFolderStatus,
  )

  val state: StateFlow<LibraryState> = combine(
    reads.browse(folders.openFolderId, filters.sort, favouriteReads.ids),
    folders.openFolderId,
    filters.state,
    searches.count,
    importTuple,
  ) { listing, folderId, filterState, matchCount, status ->
    when (listing) {
      BrowseListing.Loading -> LibraryState.Loading
      BrowseListing.Failed -> LibraryState.CouldNotLoad
      is BrowseListing.Loaded -> listing.shown(folderId, filterState, matchCount, status)
    }
  }.stateIn(viewModelScope, WhileCollected, LibraryState.Loading)

  val otherImportRunning: StateFlow<Boolean> = imports.otherImportRunning
    .stateIn(viewModelScope, WhileCollected, false)

  val anyImportRunning: StateFlow<Boolean> = bulkImports.anyImportRunning
    .stateIn(viewModelScope, WhileCollected, false)

  suspend fun openPagesWhileShown(open: (Uuid) -> Unit): Nothing = imports.openPagesWhileShown(open)

  fun preview(id: Uuid): Flow<PreviewRead?> = reads.preview(id)

  fun retry() {
    favouriteReads.retry()
    reads.retry()
  }

  fun import(files: List<PickedFile>) {
    imports.start(files = files, folderId = folders.openFolderId.value)
  }

  fun answer(answer: AlreadyInLibraryAnswer) = imports.answer(answer)

  fun showQuestion() = imports.showQuestion()

  fun dismissNote() = imports.dismissNote()

  fun resetOnReselect() {
    folders.open(null)
    filters.resetAll()
  }

  fun startBulk(source: BulkImportSource): Boolean =
    bulkImports.start(source, BulkImportOrigin.Library)

  fun onBulk(action: BulkLibraryAction) {
    when (action) {
      is BulkLibraryAction.Answer -> bulkImports.answer(action.answer)
      BulkLibraryAction.DismissNote -> bulkImports.clearReminders()
      is BulkLibraryAction.Shown -> bulkImports.setVisible(BulkVisibilitySurface.Library, action.shown)
    }
  }
}

internal data class ImportAndFolderStatus(
  val imports: ImportState,
  val refused: Boolean,
  val otherRunning: Boolean,
  val deleteFailed: Folder?,
  val bulk: BulkLibraryState,
) {
  val hasNews: Boolean get() = imports.running.isNotEmpty() || imports.note != null || bulk.hasContent
}

private fun bulkLibraryState(
  state: BulkImportState,
  origin: BulkImportOrigin,
  dismissed: Boolean,
  visibleSurfaces: Set<BulkVisibilitySurface>,
): BulkLibraryState = when {
  state is ImportTaskState.Running && origin == BulkImportOrigin.Library -> BulkLibraryState(
    runningTile = BulkRunningTile(
      sourceName = state.sourceName,
      sourceKind = state.meta,
      reading = state.reading,
      done = state.progress.done,
      total = state.progress.of,
    ),
    question = state.question.takeIf { BulkVisibilitySurface.Page !in visibleSurfaces },
  )
  state is ImportTaskState.Finished && !dismissed && BulkVisibilitySurface.Page !in visibleSurfaces -> {
    val note = when (val report = state.outcome.reportOrNull()) {
      null -> BulkLibraryNote.Failed(state.sourceName)
      else -> BulkLibraryNote.Completed(
        sourceName = state.sourceName,
        imported = report.imported.size,
        skipped = report.skipped.size,
        failed = report.failed.size,
      )
    }
    BulkLibraryState(origin = origin, note = note)
  }
  else -> BulkLibraryState()
}
