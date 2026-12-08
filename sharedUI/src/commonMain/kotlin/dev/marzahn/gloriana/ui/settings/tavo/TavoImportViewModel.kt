package dev.marzahn.gloriana.ui.settings.tavo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportState
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class TavoImportUiState(
  val importState: TavoBackupImportState,
  val backgroundRefused: Boolean,
  val otherImportRunning: Boolean,
)

class TavoImportViewModel(
  private val coordinator: TavoImportCoordinator,
) : ViewModel() {
  val state: StateFlow<TavoImportUiState> =
    combine(
      coordinator.state,
      coordinator.backgroundRefused,
      coordinator.otherImportRunning,
      ::TavoImportUiState,
    ).stateIn(
      viewModelScope,
      WhileCollected,
      TavoImportUiState(coordinator.state.value, backgroundRefused = false, otherImportRunning = false),
    )

  fun start(file: PickedFile) {
    coordinator.start(file)
  }

  fun answer(answer: AlreadyInLibraryAnswer) {
    coordinator.answer(answer)
  }

  fun onPageShown(shown: Boolean) {
    coordinator.onPageShown(shown)
  }
}
