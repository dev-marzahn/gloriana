package dev.marzahn.gloriana.ui.presets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.presets.OfferChoice
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.ui.folders.FolderRow
import dev.marzahn.gloriana.ui.folders.LibraryFolders
import dev.marzahn.gloriana.ui.folders.LibraryOrganiser
import dev.marzahn.gloriana.ui.folders.childFolderRows
import dev.marzahn.gloriana.ui.folders.folderPathOf
import dev.marzahn.gloriana.ui.lists.DefaultAndDelete
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.loaded
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

data class PresetsState(
  val listing: Listing<PresetSummary>,
  val imports: PresetImportState,
  val otherImportRunning: Boolean,
  val folders: List<FolderRow> = emptyList(),
  val folderPath: List<Folder> = emptyList(),
  val totalPresets: Int = listing.loaded?.size ?: 0,
  val allFoldersEmpty: Boolean = folders.isEmpty() && folderPath.isEmpty(),
  val deleteFailedFolder: Folder? = null,
) {
  val openFolder: Folder? get() = folderPath.lastOrNull()

  val isEmpty: Boolean
    get() = listing.loaded != null && totalPresets == 0 && allFoldersEmpty &&
      imports.running == null && imports.failures.isEmpty() && imports.waiting.isEmpty()
}

private data class PresetFolderSnapshot(
  val openFolderId: Uuid?,
  val folders: LibraryFolders,
  val deleteFailed: Folder?,
)

class PresetsViewModel(
  presets: PresetListReads,
  organiser: LibraryOrganiser,
  private val imports: PresetImports,
  private val commands: PresetCommands,
) : ViewModel() {
  val onStored: DefaultAndDelete = commands.onStored

  val folders = organiser.folderController(LibraryItemKind.Preset, viewModelScope)

  val moves = presets.movesIn(folders.openFolderId, viewModelScope)

  private val source = presets.listing(moves)

  val lastDeleted: StateFlow<Deleted?> = commands.deletions.latest

  fun focused(delete: Deleted) = commands.deletions.handled(delete)

  private val folderReads = organiser.folderReads(LibraryItemKind.Preset, presets.count, viewModelScope)

  private val folderSnapshot =
    combine(folders.openFolderId, folderReads.folders, folders.deleteFailed, ::PresetFolderSnapshot)

  val state: StateFlow<PresetsState> = combine(
    folderReads.loadedWith(source.listing),
    imports.state,
    imports.otherImportRunning,
    folderSnapshot,
  ) { listing, importState, otherRunning, snapshot ->
    val allFolders = snapshot.folders.all
    val path = folderPathOf(snapshot.openFolderId, allFolders)
    val effectiveFolderId = path.lastOrNull()?.id
    val childFolders = childFolderRows(effectiveFolderId, allFolders, snapshot.folders.directItemCounts)
    PresetsState(
      listing = listing,
      imports = importState,
      otherImportRunning = otherRunning,
      folders = childFolders,
      folderPath = path,
      totalPresets = snapshot.folders.totalItems,
      allFoldersEmpty = allFolders.isEmpty(),
      deleteFailedFolder = snapshot.deleteFailed,
    )
  }.stateIn(
    viewModelScope,
    WhileCollected,
    PresetsState(Listing.Loading, PresetImportState(), otherImportRunning = false),
  )

  suspend fun openPagesWhileShown(open: (Uuid) -> Unit): Nothing = imports.openPagesWhileShown(open)

  fun retry() {
    folderReads.retry()
    source.retry()
  }

  fun import(file: PickedFile) = imports.start(file, folders.openFolderId.value)

  fun dismissFailure(note: ImportFailureNote) = imports.dismissFailure(note)

  fun pick(choice: OfferChoice) = imports.pick(choice)

  fun copy() = imports.copy()

  fun decline() = imports.decline()

  fun resetOnReselect() {
    folders.open(null)
  }
}
