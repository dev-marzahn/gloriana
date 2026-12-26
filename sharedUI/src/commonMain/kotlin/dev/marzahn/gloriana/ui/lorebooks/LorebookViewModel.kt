package dev.marzahn.gloriana.ui.lorebooks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookPlaces
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.components.KnownTags
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.folders.LibraryOrganiser
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.ListChange
import dev.marzahn.gloriana.ui.state.WhileCollected
import dev.marzahn.gloriana.ui.state.changedBy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

typealias EntryChange = LorebookEntryFields.() -> LorebookEntryFields

sealed interface LorebookIntent {
  sealed interface OnPage : LorebookIntent

  sealed interface OnStored : OnPage

  data class Edit(val edit: DraftEdit<LorebookCopy>) : OnPage

  class ChangeTags(val change: ListChange<String>) : OnPage

  class ChangeEntry(val entryId: Uuid, val change: EntryChange) : OnPage

  data object Save : OnPage

  data object AskToDelete : OnStored

  data object CancelDelete : OnStored

  data object ConfirmDelete : OnStored

  data class Export(val target: SaveTarget) : OnStored

  data object DismissExportNote : OnStored

  data object ToggleFavourite : OnStored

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

    fun storedEntry(id: Uuid): LorebookEntry? = stored?.entries?.firstOrNull { it.id == id }

    val savedName: String? get() = stored?.name

    val shownName: String get() = draft.name.trim().ifEmpty { savedName.orEmpty() }

    val hasChanges: Boolean get() = session.hasChanges

    val canSave: Boolean get() = session.canSave(route.edited)
  }
}

class LorebookViewModel(
  private val pages: LorebookPageStates,
  private val sessions: LorebookSessions,
  private val commands: LorebookCommands,
  private val exports: LorebookExports,
  private val ids: IdFactory,
  organiser: LibraryOrganiser,
) : ViewModel() {
  private val route = MutableStateFlow<LorebookPageRoute?>(null)
  private val nameFocus = Channel<Unit>(Channel.CONFLATED)

  val focusName: Flow<Unit> = nameFocus.receiveAsFlow()

  val knownTags: StateFlow<KnownTags> = organiser.knownTags(viewModelScope)

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<LorebookPageState> = route.filterNotNull()
    .flatMapLatest(pages::of)
    .stateIn(viewModelScope, WhileCollected, LorebookPageState.Loading)

  private val storedLorebook: Flow<Uuid?> = state.map { (it as? LorebookPageState.Shown)?.stored?.id }

  private val pageFavourite = organiser.pageFavourite(FavouriteKind.Lorebook, storedLorebook, viewModelScope)
  val isFavourite: StateFlow<Boolean> = pageFavourite.isFavourite
  val favouriteAnnouncement: StateFlow<String?> = pageFavourite.announcement

  val folders = organiser.itemMover(LibraryItemKind.Lorebook, viewModelScope)
  val currentFolderId: StateFlow<Uuid?> = folders.currentFolderOf(storedLorebook)

  fun show(route: LorebookPart) {
    this.route.value = route.page
  }

  fun entryNow(entryId: Uuid): LorebookEntry? =
    (state.value as? LorebookPageState.Shown)?.let(::copyNow)?.lorebook?.entries?.firstOrNull { it.id == entryId }

  fun addEntry(): LorebookEntryRoute? {
    val page = state.value as? LorebookPageState.Shown ?: return null
    val entryId = ids.newId()
    edit(page, LorebookEdit.AddEntry(entryId))
    return page.route.entryRoute(entryId).takeIf { route ->
      sessions.current(route.edited).unsaved?.draft?.lorebook?.entries.orEmpty().any { it.id == entryId }
    }
  }

  fun on(intent: LorebookIntent) {
    when (intent) {
      LorebookIntent.Retry -> pages.retry()
      is LorebookIntent.OnPage -> (state.value as? LorebookPageState.Shown)?.let { onPage(it, intent) }
    }
  }

  private fun onPage(page: LorebookPageState.Shown, intent: LorebookIntent.OnPage) {
    val edited = page.route.edited
    when (intent) {
      is LorebookIntent.Edit -> edit(page, intent.edit)
      is LorebookIntent.ChangeTags -> copyNow(page)?.tags?.changedBy(intent.change)
        ?.let { edit(page, LorebookEdit.SetTags(it)) }
      is LorebookIntent.ChangeEntry -> entryNow(intent.entryId)?.fields
        ?.let { fields -> intent.change(fields).takeIf { it != fields } }
        ?.let { edit(page, LorebookEdit.SetEntry(intent.entryId, it)) }
      LorebookIntent.Save -> commands.save(edited)?.let { nameFocus.trySend(Unit) }
      is LorebookIntent.OnStored ->
        page.stored?.let { onStored(it, sessions.current(edited).hasChanges, intent) }
    }
  }

  private fun onStored(stored: Lorebook, hasChanges: Boolean, intent: LorebookIntent.OnStored) {
    when (intent) {
      LorebookIntent.AskToDelete -> commands.deletes.askToDelete(stored.id)
      LorebookIntent.CancelDelete -> commands.deletes.cancelDelete(stored.id)
      LorebookIntent.ConfirmDelete -> commands.deletes.confirmDelete(stored.id, stored.name)
      is LorebookIntent.Export -> if (!hasChanges) exports.start(stored.id, intent.target)
      LorebookIntent.DismissExportNote -> exports.runs.dismiss(stored.id)
      LorebookIntent.ToggleFavourite -> pageFavourite.toggle(stored.id, stored.name)
    }
  }

  private fun edit(page: LorebookPageState.Shown, edit: DraftEdit<LorebookCopy>) =
    sessions.edit(page.route.edited, pages.latestStored(page), edit)

  private fun copyNow(page: LorebookPageState.Shown): LorebookCopy? =
    sessions.current(page.route.edited).unsaved?.draft ?: pages.latestStored(page)
}
