package dev.marzahn.gloriana.ui.lorebooks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.lorebook.ListedLorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookPlacesReads
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

class LorebooksViewModel(
  places: LorebookPlacesReads,
  private val commands: LorebookCommands,
  sessions: LorebookSessions,
  private val exports: LorebookExports,
) : ViewModel() {
  private val reads = MutableStateFlow(0)

  @OptIn(ExperimentalCoroutinesApi::class)
  val listing: StateFlow<Listing<ListedLorebook>> = reads.flatMapLatest {
    combine(places.newestFirst(), sessions.storedWork.rowWork) { lorebooks, work ->
      Listing.Loaded(lorebooks, defaultId = null, work)
    }
      .onStart<Listing<ListedLorebook>> { emit(Listing.Loading) }
      .catch { emit(Listing.CouldNotLoad) }
  }.stateIn(viewModelScope, WhileCollected, Listing.Loading)

  val lastDeleted: StateFlow<Deleted?> = commands.deletions.latest

  fun focused(delete: Deleted) = commands.deletions.handled(delete)

  fun retry() = reads.update { it + 1 }

  val exportStates: StateFlow<Map<Uuid, ExportState>> = exports.runs.all

  fun on(action: RowAction.Delete) = commands.deletes.on(action)

  fun export(id: Uuid, target: SaveTarget) = exports.start(id, target)

  fun dismissExport(id: Uuid) = exports.runs.dismiss(id)
}
