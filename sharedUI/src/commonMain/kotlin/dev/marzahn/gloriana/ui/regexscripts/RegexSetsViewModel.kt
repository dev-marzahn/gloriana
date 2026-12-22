package dev.marzahn.gloriana.ui.regexscripts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.regexscripts.storage.ListedRegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetReads
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

class RegexSetsViewModel(
  reads: RegexSetReads,
  private val commands: RegexSetCommands,
  sessions: RegexSetSessions,
  private val exports: RegexSetExports,
  private val imports: RegexSetImports,
) : ViewModel() {
  private val refresh = MutableStateFlow(0)

  @OptIn(ExperimentalCoroutinesApi::class)
  val listing: StateFlow<Listing<ListedRegexSet>> = refresh.flatMapLatest {
    combine(reads.observeNewestFirst(), sessions.storedWork.rowWork) { sets, work ->
      Listing.Loaded(sets, defaultId = null, work)
    }
      .onStart<Listing<ListedRegexSet>> { emit(Listing.Loading) }
      .fallingBackTo(Listing.CouldNotLoad)
  }.stateIn(viewModelScope, WhileCollected, Listing.Loading)

  val importState: StateFlow<RegexSetImportState> = imports.state

  val otherImportRunning: StateFlow<Boolean> = imports.otherImportRunning
    .stateIn(viewModelScope, WhileCollected, false)

  val lastDeleted: StateFlow<Deleted?> = commands.deletions.latest

  val exportStates: StateFlow<Map<Uuid, ExportState>> = exports.runs.all

  suspend fun openPagesWhileShown(open: (Uuid) -> Unit): Nothing = imports.openPagesWhileShown(open)

  fun focused(delete: Deleted) = commands.deletions.handled(delete)

  fun retry() = refresh.update { it + 1 }

  fun on(action: RowAction.Delete) = commands.deletes.on(action)

  fun importZip(file: PickedFile) {
    imports.start(file)
  }

  fun dismissImportFailure() = imports.dismissFailure()

  fun export(id: Uuid, target: SaveTarget) = exports.exportSet(id, target)

  fun dismissExport(id: Uuid) = exports.runs.dismiss(id)
}
