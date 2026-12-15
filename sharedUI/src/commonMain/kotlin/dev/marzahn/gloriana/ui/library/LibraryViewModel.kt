package dev.marzahn.gloriana.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.importing.reportOrNull
import dev.marzahn.gloriana.ui.bulkimport.BulkImportCoordinator
import dev.marzahn.gloriana.ui.bulkimport.BulkImportFinished
import dev.marzahn.gloriana.ui.bulkimport.BulkImportOrigin
import dev.marzahn.gloriana.ui.bulkimport.BulkVisibilitySurface
import dev.marzahn.gloriana.ui.characters.CharacterImports
import dev.marzahn.gloriana.ui.characters.ImportState
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

data class CharacterTile(val id: Uuid, val name: String, val avatarPath: String?)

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
    val bulk: BulkLibraryState = BulkLibraryState(),
  ) : LibraryState
}

sealed interface PreviewRead {
  data class Shown(val preview: CharacterPreview) : PreviewRead

  data object Unreadable : PreviewRead
}

private sealed interface Listing {
  data object Loading : Listing

  data object Failed : Listing

  data class Loaded(val characters: List<CharacterSummary>) : Listing
}

class LibraryViewModel(
  private val repository: CharacterRepository,
  private val imports: CharacterImports,
  private val bulkImports: BulkImportCoordinator,
  private val assets: AssetFiles,
) : ViewModel() {
  private val attempt = MutableStateFlow(0)

  @OptIn(ExperimentalCoroutinesApi::class)
  private val listing: Flow<Listing> = attempt.flatMapLatest {
    repository.characters()
      .map<List<CharacterSummary>, Listing> { Listing.Loaded(it) }
      .onStart { emit(Listing.Loading) }
      .catch { emit(Listing.Failed) }
  }

  private val bulkState: Flow<BulkLibraryState> = combine(
    bulkImports.state,
    bulkImports.origin,
    bulkImports.libraryFinished,
    bulkImports.libraryNoteDismissed,
    bulkImports.visibleSurfaces,
    ::bulkLibraryState,
  )

  val state: StateFlow<LibraryState> =
    combine(
      listing,
      imports.state,
      imports.backgroundRefused,
      imports.otherImportRunning,
      bulkState,
      ::libraryState,
    ).stateIn(viewModelScope, WhileCollected, LibraryState.Loading)

  val otherImportRunning: StateFlow<Boolean> = imports.otherImportRunning
    .stateIn(viewModelScope, WhileCollected, false)

  val anyImportRunning: StateFlow<Boolean> = bulkImports.anyImportRunning
    .stateIn(viewModelScope, WhileCollected, false)

  suspend fun openPagesWhileShown(open: (Uuid) -> Unit): Nothing = imports.openPagesWhileShown(open)

  fun preview(id: Uuid): Flow<PreviewRead?> = repository.storedCharacter(id).map { stored ->
    when (stored) {
      null -> null
      is StoredCharacter.Unreadable -> PreviewRead.Unreadable
      is StoredCharacter.Readable -> PreviewRead.Shown(previewOf(stored.character))
    }
  }

  fun retry() {
    attempt.value++
  }

  fun import(files: List<PickedFile>) = imports.start(files)

  fun answer(answer: AlreadyInLibraryAnswer) = imports.answer(answer)

  fun showQuestion() = imports.showQuestion()

  fun dismissNote() = imports.dismissNote()

  fun startBulk(source: BulkImportSource): Boolean =
    bulkImports.start(source, BulkImportOrigin.Library)

  fun onBulk(action: BulkLibraryAction) {
    when (action) {
      is BulkLibraryAction.Answer -> bulkImports.answer(action.answer)
      BulkLibraryAction.DismissNote -> bulkImports.dismissLibraryNote()
      is BulkLibraryAction.Shown -> bulkImports.setVisible(BulkVisibilitySurface.Library, action.shown)
    }
  }

  private fun previewOf(character: Character) = CharacterPreview(
    id = character.id,
    name = character.fields.name,
    creator = character.fields.creator,
    version = character.fields.characterVersion,
    description = character.fields.description,
    avatarPath = character.avatar?.let(assets::pathOf),
  )

  private fun libraryState(
    listing: Listing,
    imports: ImportState,
    importRefused: Boolean,
    otherImportRunning: Boolean,
    bulk: BulkLibraryState,
  ): LibraryState =
    when (listing) {
      Listing.Loading -> LibraryState.Loading
      Listing.Failed -> LibraryState.CouldNotLoad
      is Listing.Loaded -> {
        val tiles = listing.characters.map { CharacterTile(it.id, it.name, it.avatar?.let(assets::pathOf)) }
        if (tiles.isEmpty() && imports == ImportState() && !bulk.hasContent) {
          LibraryState.Empty
        } else {
          LibraryState.Shown(tiles, imports, importRefused, otherImportRunning, bulk)
        }
      }
    }
}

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
