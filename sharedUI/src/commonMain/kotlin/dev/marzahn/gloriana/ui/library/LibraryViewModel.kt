package dev.marzahn.gloriana.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.map
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.BulkImportState
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceKind
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.importing.reportOrNull
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.search.CharacterSearchQuery
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.logic.search.LibrarySearch
import dev.marzahn.gloriana.logic.settings.LibrarySorts
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.logic.tags.tagsWithCounts
import dev.marzahn.gloriana.ui.bulkimport.BulkImportCoordinator
import dev.marzahn.gloriana.ui.bulkimport.BulkImportFinished
import dev.marzahn.gloriana.ui.bulkimport.BulkImportOrigin
import dev.marzahn.gloriana.ui.bulkimport.BulkVisibilitySurface
import dev.marzahn.gloriana.ui.characters.CharacterImports
import dev.marzahn.gloriana.ui.characters.ImportState
import dev.marzahn.gloriana.ui.folders.HasLorebookFilter
import dev.marzahn.gloriana.ui.folders.LibraryFilterController
import dev.marzahn.gloriana.ui.folders.LibraryFilterState
import dev.marzahn.gloriana.ui.folders.LibraryFolderController
import dev.marzahn.gloriana.ui.folders.folderPathOf
import dev.marzahn.gloriana.ui.folders.tagsFilterResultCount
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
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

private sealed interface BrowseListing {
  data object Loading : BrowseListing

  data object Failed : BrowseListing

  data class Loaded(
    val characters: List<CharacterSummary>,
    val totalCharacters: Int,
    val allFolders: List<Folder>,
    val directItemCounts: Map<Uuid, Int>,
    val favouriteIds: Set<Uuid>,
  ) : BrowseListing
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
  private val repository: CharacterRepository,
  private val search: LibrarySearch,
  private val folderRepository: FolderRepository,
  tags: TagRepository,
  favourites: FavouriteRepository,
  sorts: LibrarySorts,
  private val imports: CharacterImports,
  private val bulkImports: BulkImportCoordinator,
  private val assets: AssetFiles,
  messages: AppMessages,
) : ViewModel() {
  private val attempt = MutableStateFlow(0)

  val folders = LibraryFolderController(LibraryItemKind.Character, folderRepository, messages, viewModelScope)
  val lorebookFilter = HasLorebookFilter()
  val filters = LibraryFilterController(
    sort = sorts.sorts.map { it.characters }.distinctUntilChanged(),
    onSetSort = sorts::setCharacterSort,
    lorebookFilter = lorebookFilter,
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
  private val favouriteIds: Flow<Set<Uuid>> =
    favourites.favouriteIds(FavouriteKind.Character).catch { emit(emptySet()) }

  val searchResults: Flow<PagingData<CharacterTile>> = searchQuery
    .flatMapLatest { query ->
      if (query == null) flowOf(PagingData.empty()) else search.characters(query).catch { emit(PagingData.empty()) }
    }
    .catch { emit(PagingData.empty()) }
    .cachedIn(viewModelScope)
    .combine(favouriteIds) { pagingData, favIds ->
      pagingData.map { summary -> tileOf(summary, summary.id in favIds) }
    }

  val searchCount: StateFlow<Int> = searchQuery
    .flatMapLatest { query -> if (query == null) flowOf(0) else search.characterCount(query) }
    .catch { emit(0) }
    .stateIn(viewModelScope, WhileCollected, 0)

  val characterTags: StateFlow<List<TagWithCount>> = tags.tagsWithCounts(LibraryItemKind.Character)
    .catch { emit(emptyList()) }
    .stateIn(viewModelScope, WhileCollected, emptyList())

  private val totalCharacters: Flow<Int> = repository.characterCount().catch { emit(0) }

  private val browseListing: Flow<BrowseListing> = attempt.flatMapLatest {
    combine(folders.openFolderId, filters.sort, ::Pair).flatMapLatest { (folderId, currentSort) ->
      combine(
        repository.charactersInFolder(folderId, currentSort),
        totalCharacters,
        folderRepository.folders(LibraryItemKind.Character),
        folderRepository.directItemCounts(LibraryItemKind.Character),
        favouriteIds,
      ) { chars, total, folderList, counts, favIds ->
        BrowseListing.Loaded(chars, total, folderList, counts, favIds) as BrowseListing
      }
    }
      .onStart { emit(BrowseListing.Loading) }
      .catch { emit(BrowseListing.Failed) }
  }

  private val bulkState: Flow<BulkLibraryState> = combine(
    bulkImports.state,
    bulkImports.origin,
    bulkImports.libraryFinished,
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
    browseListing,
    folders.openFolderId,
    filters.state,
    searchCount,
    importTuple,
  ) { listing, folderId, filterState, matchCount, status ->
    buildLibraryState(listing, folderId, filterState, matchCount, status, ::tileOf)
  }.stateIn(viewModelScope, WhileCollected, LibraryState.Loading)

  val otherImportRunning: StateFlow<Boolean> = imports.otherImportRunning
    .stateIn(viewModelScope, WhileCollected, false)

  val anyImportRunning: StateFlow<Boolean> = bulkImports.anyImportRunning
    .stateIn(viewModelScope, WhileCollected, false)

  suspend fun openPagesWhileShown(open: (Uuid) -> Unit): Nothing = imports.openPagesWhileShown(open)

  fun preview(id: Uuid): Flow<PreviewRead?> = repository.storedCharacter(id).map { stored ->
    when (stored) {
      null -> null
      is StoredCharacter.Unreadable -> PreviewRead.Unreadable
      is StoredCharacter.Readable -> PreviewRead.Shown(previewOf(stored.character, assets))
    }
  }

  fun retry() {
    attempt.value++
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
      BulkLibraryAction.DismissNote -> bulkImports.dismissLibraryNote()
      is BulkLibraryAction.Shown -> bulkImports.setVisible(BulkVisibilitySurface.Library, action.shown)
    }
  }

  private fun tileOf(summary: CharacterSummary, favourite: Boolean) = CharacterTile(
    id = summary.id,
    name = summary.name,
    avatarPath = summary.avatar?.let(assets::pathOf),
    favourite = favourite,
  )
}

private data class ImportAndFolderStatus(
  val imports: ImportState,
  val refused: Boolean,
  val otherRunning: Boolean,
  val deleteFailed: Folder?,
  val bulk: BulkLibraryState,
)

private fun buildLibraryState(
  listing: BrowseListing,
  folderId: Uuid?,
  filterState: LibraryFilterState<CharacterSort>,
  matchCount: Int,
  status: ImportAndFolderStatus,
  tileOf: (CharacterSummary, Boolean) -> CharacterTile,
): LibraryState = when (listing) {
  BrowseListing.Loading -> LibraryState.Loading
  BrowseListing.Failed -> LibraryState.CouldNotLoad
  is BrowseListing.Loaded -> {
    val hasAnything = listing.totalCharacters > 0 ||
      listing.allFolders.isNotEmpty() ||
      status.imports.running.isNotEmpty() ||
      status.imports.note != null ||
      status.bulk.hasContent ||
      filterState.isSearchingOrFiltering
    if (!hasAnything) {
      LibraryState.Empty
    } else {
      val path = folderPathOf(folderId, listing.allFolders)
      val effectiveFolderId = path.lastOrNull()?.id
      val childCountsByParent = listing.allFolders.groupingBy { it.parentId }.eachCount()
      val childFolders = listing.allFolders
        .filter { it.parentId == effectiveFolderId }
        .map { folder ->
          FolderTileItem(
            folder = folder,
            directItemCount = listing.directItemCounts[folder.id] ?: 0,
            directFolderCount = childCountsByParent[folder.id] ?: 0,
          )
        }
      LibraryState.Shown(
        tiles = listing.characters.map { summary -> tileOf(summary, summary.id in listing.favouriteIds) },
        imports = status.imports,
        importRefused = status.refused,
        otherImportRunning = status.otherRunning,
        folders = childFolders,
        folderPath = path,
        totalCharacters = listing.totalCharacters,
        filters = filterState,
        searchCount = matchCount,
        tagsResultCount = tagsFilterResultCount(
          filterState.isSearchingOrFiltering,
          matchCount,
          listing.characters.size,
        ),
        openFolderHasSubFolders = effectiveFolderId != null && (childCountsByParent[effectiveFolderId] ?: 0) > 0,
        deleteFailedFolder = status.deleteFailed,
        bulk = status.bulk,
      )
    }
  }
}

private fun previewOf(character: Character, assets: AssetFiles) = CharacterPreview(
  id = character.id,
  name = character.fields.name,
  avatarPath = character.avatar?.let(assets::pathOf),
  creator = character.fields.creator,
  version = character.fields.characterVersion,
  description = character.fields.description,
)

private fun bulkLibraryState(
  state: BulkImportState,
  origin: BulkImportOrigin,
  libraryFinished: BulkImportFinished?,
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
  libraryFinished != null && !dismissed -> {
    val note = when (val report = libraryFinished.outcome.reportOrNull()) {
      null -> BulkLibraryNote.Failed(libraryFinished.sourceName)
      else -> BulkLibraryNote.Completed(
        sourceName = libraryFinished.sourceName,
        imported = report.imported.size,
        skipped = report.skipped.size,
        failed = report.failed.size,
      )
    }
    BulkLibraryState(note = note)
  }
  else -> BulkLibraryState()
}
