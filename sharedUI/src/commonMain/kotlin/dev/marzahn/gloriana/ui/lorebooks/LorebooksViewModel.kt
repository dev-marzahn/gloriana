package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.ListedLorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.search.LorebookSearchQuery
import dev.marzahn.gloriana.logic.search.LorebookSort
import dev.marzahn.gloriana.logic.settings.LibrarySorts
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.folders.LibraryListSort
import dev.marzahn.gloriana.ui.folders.LibraryListTarget
import dev.marzahn.gloriana.ui.folders.LibraryListViewModel
import dev.marzahn.gloriana.ui.folders.LibraryOrganiser
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.lists.listingReads
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class LorebooksViewModel(
  lorebooks: LorebookListReads,
  private val commands: LorebookCommands,
  sessions: LorebookSessions,
  private val exports: LorebookExports,
  organiser: LibraryOrganiser,
  sorts: LibrarySorts,
) : LibraryListViewModel<ListedLorebook, LorebookSort, LorebookSearchQuery, LorebookItem>(
  target = LibraryListTarget(
    kind = LibraryItemKind.Lorebook,
    favouriteKind = FavouriteKind.Lorebook,
    totalItems = lorebooks.count,
    exposeBrowseFavourites = true,
  ),
  organiser = organiser,
  sort = LibraryListSort(
    initial = LorebookSort.NewestFirst,
    flow = sorts.sorts.map { it.lorebooks }.distinctUntilChanged(),
    onSet = sorts::setLorebookSort,
  ),
  search = lorebooks.search,
) {
  private val reads = listingReads<ListedLorebook>()

  override val listing: StateFlow<Listing<ListedLorebook>> = reads.follow(key = Unit) {
    inCurrentFolder(lorebooks::inFolder)
      .combine(sessions.storedWork.rowWork) { rows, work -> Listing.Loaded(rows, defaultId = null, work) }
  }.withFolders()

  override val lastDeleted: StateFlow<Deleted?> = commands.deletions.latest

  val exportStates: StateFlow<Map<Uuid, ExportState>> = exports.runs.all

  override fun focused(delete: Deleted) = commands.deletions.handled(delete)

  override fun retryItems() = reads.retry()

  fun on(action: RowAction.Delete) = commands.deletes.on(action)

  fun export(id: Uuid, target: SaveTarget) = exports.start(id, target)

  fun dismissExport(id: Uuid) = exports.runs.dismiss(id)
}
