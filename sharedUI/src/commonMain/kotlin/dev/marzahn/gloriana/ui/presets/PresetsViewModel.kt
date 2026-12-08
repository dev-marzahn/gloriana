package dev.marzahn.gloriana.ui.presets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.ShippedDefaultsAtStart
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.presets.PresetLookup
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.ui.lists.DefaultAndDelete
import dev.marzahn.gloriana.ui.lists.DefaultedListing
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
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
) {
  val isEmpty: Boolean
    get() = listing.loaded?.isEmpty() == true && imports.running == null &&
      imports.failures.isEmpty() && imports.waiting.isEmpty()
}

class PresetsViewModel(
  repository: PresetRepository,
  lookup: PresetLookup,
  private val imports: PresetImports,
  private val commands: PresetCommands,
  shippedDefaults: ShippedDefaultsAtStart,
  sessions: PresetSessions,
) : ViewModel() {
  val onStored: DefaultAndDelete = commands.onStored

  val moves = UserOrderMoves(viewModelScope, repository.order, repository.presets(), PresetSummary::id)

  private val source =
    DefaultedListing(moves, lookup.default(), sessions.storedWork.rowWork, shippedDefaults.written::await)

  val lastDeleted: StateFlow<Deleted?> = commands.deletions.latest

  fun focused(delete: Deleted) = commands.deletions.handled(delete)

  val state: StateFlow<PresetsState> = combine(
    source.listing,
    imports.state,
    imports.otherImportRunning,
    ::PresetsState,
  ).stateIn(
    viewModelScope,
    WhileCollected,
    PresetsState(Listing.Loading, PresetImportState(), otherImportRunning = false),
  )

  suspend fun openPagesWhileShown(open: (Uuid) -> Unit): Nothing = imports.openPagesWhileShown(open)

  fun retry() = source.retry()

  fun import(file: PickedFile) = imports.start(file)

  fun dismissFailure(note: ImportFailureNote) = imports.dismissFailure(note)

  fun pick(choice: OfferChoice) = imports.pick(choice)

  fun copy() = imports.copy()

  fun decline() = imports.decline()
}
