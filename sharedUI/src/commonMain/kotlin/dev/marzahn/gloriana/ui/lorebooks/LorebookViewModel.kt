package dev.marzahn.gloriana.ui.lorebooks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.favourites.FavouriteToggleResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookPlaces
import dev.marzahn.gloriana.logic.lorebook.LorebookPlacesReads
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.logic.tags.tagsWithCounts
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.folders.ItemFolderMover
import dev.marzahn.gloriana.ui.folders.PageFavouriteController
import dev.marzahn.gloriana.ui.itempages.newPageUntilSaved
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.favourite_added
import dev.marzahn.gloriana.ui.resources.favourite_failed
import dev.marzahn.gloriana.ui.resources.favourite_removed
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

sealed interface LorebookIntent {
  sealed interface OnPage : LorebookIntent

  sealed interface OnStored : OnPage

  data class Edit(val edit: DraftEdit<LorebookCopy>) : OnPage

  data object Save : OnPage

  data object AskToDelete : OnStored

  data object CancelDelete : OnStored

  data object ConfirmDelete : OnStored

  data class Export(val target: SaveTarget) : OnStored

  data object DismissExportNote : OnStored

  data object Retry : LorebookIntent
}

sealed interface LorebookPageState {
  val isNew: Boolean get() = this is Shown && stored == null

  data object Loading : LorebookPageState

  data object CouldNotLoad : LorebookPageState

  data object Gone : LorebookPageState

  data class Shown(
    val route: LorebookPageRoute,
    val stored: Lorebook?,
    val places: LorebookPlaces,
    val session: LorebookSession,
    val export: ExportState? = null,
    val storedTags: List<String> = emptyList(),
  ) : LorebookPageState {
    val storedCopy: LorebookCopy? get() = stored?.let { LorebookCopy(it, storedTags) }

    val draftCopy: LorebookCopy = session.unsaved?.draft ?: storedCopy ?: LorebookCopy(blankLorebook(route.edited))

    val draft: Lorebook get() = draftCopy.lorebook

    val tags: List<String> get() = draftCopy.tags

    val storedEntryIds: Set<Uuid> = stored?.entries.orEmpty().mapTo(HashSet()) { it.id }

    val savedName: String? get() = stored?.name

    val shownName: String get() = draft.name.trim().ifEmpty { savedName.orEmpty() }

    val hasChanges: Boolean get() = session.unsaved?.hasChanges == true

    val canSave: Boolean get() = session.canSave(route.edited)

    val losesEditsOnLeave: Boolean get() = session.losesEditsOnLeave
  }
}

sealed interface KnownTags {
  data object Loading : KnownTags

  data class Loaded(val tags: List<TagWithCount>) : KnownTags

  data object CouldNotLoad : KnownTags
}

private sealed interface PlacesRead {
  data object Reading : PlacesRead

  data class Read(val places: LorebookPlaces) : PlacesRead

  data object Failed : PlacesRead
}

class LorebookViewModel(
  private val repository: LorebookRepository,
  private val places: LorebookPlacesReads,
  private val sessions: LorebookSessions,
  private val commands: LorebookCommands,
  private val exports: LorebookExports,
  private val ids: IdFactory,
  private val tags: TagRepository,
  private val favourites: FavouriteRepository,
  private val folderRepository: FolderRepository,
  private val messages: AppMessages,
) : ViewModel() {
  private val route = MutableStateFlow<LorebookPageRoute?>(null)
  private val reads = StoredReads.rows<LorebookCopy>()
  private val placeReads = MutableStateFlow(0)
  private val nameFocus = Channel<Unit>(Channel.CONFLATED)

  val folders = ItemFolderMover(LibraryItemKind.Lorebook, folderRepository, messages, viewModelScope)
  private val pageFavourite = PageFavouriteController(FavouriteKind.Lorebook, favourites, messages, viewModelScope)
  val favouriteAnnouncement: StateFlow<String?> = pageFavourite.announcement

  val focusName: Flow<Unit> = nameFocus.receiveAsFlow()

  val knownTags: StateFlow<KnownTags> = tags.tagsWithCounts()
    .map<List<TagWithCount>, KnownTags>(KnownTags::Loaded)
    .fallingBackTo(KnownTags.CouldNotLoad)
    .stateIn(viewModelScope, WhileCollected, KnownTags.Loading)

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<LorebookPageState> = route.filterNotNull()
    .flatMapLatest(::pageState)
    .stateIn(viewModelScope, WhileCollected, LorebookPageState.Loading)

  @OptIn(ExperimentalCoroutinesApi::class)
  val isFavourite: StateFlow<Boolean> = state
    .map { (it as? LorebookPageState.Shown)?.stored?.id }
    .flatMapLatest { id ->
      if (id == null) flowOf(false) else favourites.isFavourite(FavouriteKind.Lorebook, id).fallingBackTo(false)
    }
    .stateIn(viewModelScope, WhileCollected, false)

  @OptIn(ExperimentalCoroutinesApi::class)
  val currentFolderId: StateFlow<Uuid?> = state
    .map { (it as? LorebookPageState.Shown)?.stored?.id }
    .flatMapLatest { id ->
      if (id == null) flowOf(null) else folderRepository.folderOf(LibraryItemKind.Lorebook, id).fallingBackTo(null)
    }
    .stateIn(viewModelScope, WhileCollected, null)

  fun show(route: LorebookPart) {
    this.route.value = route.page
  }

  fun toggleFavourite(id: Uuid, name: String) = pageFavourite.toggle(id, name)

  fun losesEditsOnLeave(): Boolean = (state.value as? LorebookPageState.Shown)?.losesEditsOnLeave == true

  fun addEntry(): LorebookEntryRoute? {
    val page = state.value as? LorebookPageState.Shown ?: return null
    val entryId = ids.newId()
    sessions.edit(page.route.edited, latestStored(page), LorebookEdit.AddEntry(entryId))
    return page.route.entryRoute(entryId).takeIf { route ->
      sessions.current(route.edited).unsaved?.draft?.lorebook?.entries.orEmpty().any { it.id == entryId }
    }
  }

  fun on(intent: LorebookIntent) {
    when (intent) {
      LorebookIntent.Retry -> {
        reads.retry()
        placeReads.update { it + 1 }
      }
      is LorebookIntent.OnPage -> (state.value as? LorebookPageState.Shown)?.let { onPage(it, intent) }
    }
  }

  private fun onPage(page: LorebookPageState.Shown, intent: LorebookIntent.OnPage) {
    val edited = page.route.edited
    when (intent) {
      is LorebookIntent.Edit -> sessions.edit(edited, latestStored(page), intent.edit)
      LorebookIntent.Save -> commands.save(edited)?.let { nameFocus.trySend(Unit) }
      is LorebookIntent.OnStored -> page.stored?.let { onStored(it, page.hasChanges, intent) }
    }
  }

  private fun onStored(stored: Lorebook, hasChanges: Boolean, intent: LorebookIntent.OnStored) {
    when (intent) {
      LorebookIntent.AskToDelete -> commands.deletes.askToDelete(stored.id)
      LorebookIntent.CancelDelete -> commands.deletes.cancelDelete(stored.id)
      LorebookIntent.ConfirmDelete -> commands.deletes.confirmDelete(stored.id, stored.name)
      is LorebookIntent.Export -> if (!hasChanges) exports.start(stored.id, intent.target)
      LorebookIntent.DismissExportNote -> exports.runs.dismiss(stored.id)
    }
  }

  private fun latestStored(page: LorebookPageState.Shown): LorebookCopy? =
    (reads.latest(page.route) as? StoredValue.Found)?.value ?: page.storedCopy

  private fun pageState(route: LorebookPageRoute): Flow<LorebookPageState> = when (route) {
    is NewLorebookRoute -> sessions.session(route.edited).newPageUntilSaved(
      savedAs = { session ->
        LorebookRoute(route.opening.id, folderName = route.folderName).takeIf { session.saved }
      },
      savedPage = ::pageState,
      newPage = { session -> LorebookPageState.Shown(route, null, LorebookPlaces.Nowhere, session) },
    )
    is LorebookRoute -> combine(
      follow(route),
      placesOf(route.id),
      sessions.session(route.edited),
      exports.runs.state(route.id),
    ) { row, at, session, export ->
      when (row) {
        StoredValue.Loading -> LorebookPageState.Loading
        StoredValue.CouldNotLoad -> LorebookPageState.CouldNotLoad
        StoredRow.Gone -> LorebookPageState.Gone
        is StoredValue.Found -> when (at) {
          PlacesRead.Reading -> LorebookPageState.Loading
          PlacesRead.Failed -> LorebookPageState.CouldNotLoad
          is PlacesRead.Read -> LorebookPageState.Shown(
            route = route,
            stored = row.value.lorebook,
            places = at.places,
            session = session,
            export = export,
            storedTags = row.value.tags,
          )
        }
      }
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun placesOf(id: Uuid): Flow<PlacesRead> = placeReads.flatMapLatest {
    places.of(id)
      .map<LorebookPlaces, PlacesRead>(PlacesRead::Read)
      .onStart { emit(PlacesRead.Reading) }
      .fallingBackTo(PlacesRead.Failed)
  }

  private fun follow(route: LorebookRoute): Flow<StoredRow<LorebookCopy>> =
    reads.follow(route) {
      combine(
        repository.lorebook(route.id),
        tags.tagsOf(LibraryItemKind.Lorebook, route.id).map { list -> list.map { it.name } },
      ) { lorebook, tagNames ->
        lorebook?.let { LorebookCopy(it, tagNames) }
      }
    }.onEach { row -> if (row is StoredValue.Found) sessions.storedNow(route.edited, row.value) }
}
