package dev.marzahn.gloriana.ui.bulkimport

import androidx.lifecycle.ViewModel
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.BulkImportState
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.presets.OfferChoice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class BulkImportUiState(
  val importState: BulkImportState = ImportTaskState.Idle,
  val backgroundRefused: Boolean = false,
  val otherImportRunning: Boolean = false,
  val samplers: BulkSamplerQueueState = BulkSamplerQueueState(),
)

internal class BulkImportActions(
  val onBack: () -> Unit = {},
  val onPickFolder: () -> Unit = {},
  val onPickSillyTavernFolder: () -> Unit = {},
  val onPickZip: () -> Unit = {},
  val onAnswer: (AlreadyInLibraryAnswer) -> Unit = {},
  val samplers: BulkSamplerActions = BulkSamplerActions(),
)

internal class BulkSamplerActions(
  val onPick: (OfferChoice) -> Unit = {},
  val onCopy: () -> Unit = {},
  val onDecline: () -> Unit = {},
  val onSkipRest: () -> Unit = {},
)

class BulkImportOriginState(
  val state: Flow<BulkImportUiState>,
  val initial: BulkImportUiState,
)

class BulkImportViewModel(private val coordinator: BulkImportCoordinator) : ViewModel() {
  fun originState(origin: BulkImportOrigin): BulkImportOriginState {
    val view = coordinator.viewFor(origin)
    return BulkImportOriginState(
      state = combine(
        view.state,
        coordinator.backgroundRefused,
        coordinator.otherImportRunning,
        view.samplers,
        ::BulkImportUiState,
      ),
      initial = BulkImportUiState(
        importState = view.currentState(),
        samplers = view.currentSamplers(),
      ),
    )
  }

  fun startFolder(folder: PickedFolder, origin: BulkImportOrigin) {
    coordinator.start(BulkImportSource.Folder(folder), origin)
  }

  fun startSillyTavernFolder(folder: PickedFolder, origin: BulkImportOrigin) {
    coordinator.start(BulkImportSource.SillyTavernDataFolder(folder), origin)
  }

  fun startZip(file: PickedFile, origin: BulkImportOrigin) {
    coordinator.start(BulkImportSource.Zip(file), origin)
  }

  fun answer(answer: AlreadyInLibraryAnswer) {
    coordinator.answer(answer)
  }

  fun pickOfferChoice(choice: OfferChoice) {
    coordinator.samplerQueue.pick(choice)
  }

  fun copyOffer() {
    coordinator.samplerQueue.copy()
  }

  fun declineOffer() {
    coordinator.samplerQueue.decline()
  }

  fun skipRemainingOffers() {
    coordinator.samplerQueue.skipRest()
  }

  suspend fun onResultShown(result: BulkImportFinished) {
    coordinator.onResultShown(result)
  }

  fun onPageShown(shown: Boolean) {
    coordinator.setVisible(BulkVisibilitySurface.Page, shown)
  }
}
