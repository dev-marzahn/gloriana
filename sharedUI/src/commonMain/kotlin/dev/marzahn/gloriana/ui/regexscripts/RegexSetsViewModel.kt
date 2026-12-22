package dev.marzahn.gloriana.ui.regexscripts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.regexscripts.storage.ListedRegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetReads
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.lists.listingReads
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

class RegexSetsViewModel(
  setReads: RegexSetReads,
  private val commands: RegexSetCommands,
  sessions: RegexSetSessions,
  private val exports: RegexSetExports,
  private val imports: RegexSetImports,
) : ViewModel() {
  private val reads = listingReads<ListedRegexSet>()

  val listing: StateFlow<Listing<ListedRegexSet>> = reads.follow(key = Unit) {
    combine(setReads.observeNewestFirst(), sessions.storedWork.rowWork) { sets, work ->
      Listing.Loaded(sets, defaultId = null, work)
    }
  }.stateIn(viewModelScope, WhileCollected, Listing.Loading)

  val importState: StateFlow<RegexSetImportState> = imports.state

  val otherImportRunning: StateFlow<Boolean> = imports.otherImportRunning
    .stateIn(viewModelScope, WhileCollected, false)

  val lastDeleted: StateFlow<Deleted?> = commands.deletions.latest

  val exportStates: StateFlow<Map<Uuid, ExportState>> = exports.runs.all

  suspend fun openPagesWhileShown(open: (Uuid) -> Unit): Nothing = imports.openPagesWhileShown(open)

  fun focused(delete: Deleted) = commands.deletions.handled(delete)

  fun retry() = reads.retry()

  fun on(action: RowAction.Delete) = commands.deletes.on(action)

  fun importZip(file: PickedFile) {
    imports.start(file)
  }

  fun dismissImportFailure() = imports.dismissFailure()

  fun export(id: Uuid, target: SaveTarget) = exports.exportSet(id, target)

  fun dismissExport(id: Uuid) = exports.runs.dismiss(id)
}
