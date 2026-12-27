package dev.marzahn.gloriana.ui.lorebooks

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import dev.marzahn.gloriana.logic.lorebook.ListedLorebook
import dev.marzahn.gloriana.logic.search.LorebookSort
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.FadingMark
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowSelection
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.RowExportActions
import dev.marzahn.gloriana.ui.files.rememberFileSaver
import dev.marzahn.gloriana.ui.folders.FolderDialog
import dev.marzahn.gloriana.ui.folders.FolderMoveItem
import dev.marzahn.gloriana.ui.folders.LibraryBrowseState
import dev.marzahn.gloriana.ui.folders.LibraryKindRows
import dev.marzahn.gloriana.ui.folders.LibraryListContext
import dev.marzahn.gloriana.ui.folders.LibraryListHost
import dev.marzahn.gloriana.ui.folders.LibraryListRowCallbacks
import dev.marzahn.gloriana.ui.folders.libraryListBody
import dev.marzahn.gloriana.ui.folders.libraryListKeys
import dev.marzahn.gloriana.ui.lists.DeleteFocus
import dev.marzahn.gloriana.ui.lists.FavouriteRowMark
import dev.marzahn.gloriana.ui.lists.KeyHints
import dev.marzahn.gloriana.ui.lists.KeyedColumn
import dev.marzahn.gloriana.ui.lists.KeyedList
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowDeleteQuestions
import dev.marzahn.gloriana.ui.lists.RowIdentity
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.lists.StoredRows
import dev.marzahn.gloriana.ui.lists.deleteMenuItem
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.lists.loaded
import dev.marzahn.gloriana.ui.lists.rememberFocusAfterDelete
import dev.marzahn.gloriana.ui.lists.rememberKeyedList
import dev.marzahn.gloriana.ui.lists.rowDeleteNotes
import dev.marzahn.gloriana.ui.lists.rowsAtWork
import dev.marzahn.gloriana.ui.lists.topLevelListPadding
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.TitleControls
import dev.marzahn.gloriana.ui.navigation.TitleCreate
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_lorebook
import dev.marzahn.gloriana.ui.resources.everywhere_mark
import dev.marzahn.gloriana.ui.resources.folder_move_to
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_drive_file_move
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.resources.lorebooks_empty
import dev.marzahn.gloriana.ui.resources.lorebooks_empty_text
import dev.marzahn.gloriana.ui.resources.lorebooks_nothing_picked
import dev.marzahn.gloriana.ui.resources.lorebooks_nothing_picked_text
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.state.rememberSavedUuid
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

private val StoredLorebookRows = StoredRows(
  RowIdentity<ListedLorebook>({ it.item.id }) { it.item.name },
  DefaultDeletion.Allowed,
) { listed, work, onConfirm, onDismiss ->
  LorebookDeleteQuestion(work, listed.item.name, listed.item.entryCount, listed.places, onConfirm, onDismiss)
}

@Composable
fun LorebooksLibrary(
  kindPicker: @Composable (edgePadding: Dp) -> Unit,
  listState: LazyListState,
  modifier: Modifier = Modifier,
) {
  val viewModel: LorebooksViewModel = koinViewModel()
  val exports by viewModel.exportStates.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val ids: IdFactory = koinInject()
  var exporting by rememberSavedUuid()
  val saver = rememberFileSaver { target -> exporting?.let { id -> viewModel.export(id, target) } }
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val shown = RowsShown(navigator.shownLorebook(), navigator.lorebookPageInDetail()).onlyOnWorkbench(onWorkbench)
  LibraryListHost(viewModel, LorebooksFolderCopy) { host ->
    val openFolder = host.browse.openFolder
    val actions = LorebooksActions(
      onCreate = { navigator.createLorebook(ids, openFolder?.id, openFolder?.name) },
      onRetry = viewModel::retry,
      rows = LorebookRowActions(
        onOpen = { id -> navigator.pickLorebook(id, folderName = openFolder?.name) },
        onRow = viewModel::on,
        export = RowExportActions(
          onExport = { listed -> exporting = listed.item.id; saver.chooseFor(listed.item.name) },
          onDismiss = viewModel::dismissExport,
        ),
        onMove = { listed ->
          host.onOpenDialog(FolderDialog.MoveItem(FolderMoveItem(listed.item.id, listed.item.name), openFolder?.id))
        },
      ),
      browse = host.browseActions,
    )
    LorebooksContent(
      host.listing, host.browse, host.searchResults, actions, shown, kindPicker, modifier, host.focus, exports,
      listState,
    )
    RowDeleteQuestions(
      host.listing.rowsAtWork(StoredLorebookRows, shown.pageInDetail), StoredLorebookRows, actions.rows.onRow,
    )
  }
}

@Composable
internal fun LorebooksContent(
  listing: Listing<ListedLorebook>,
  browse: LibraryBrowseState<LorebookSort>,
  searchResults: LazyPagingItems<ListedLorebook>?,
  actions: LorebooksActions,
  shown: RowsShown,
  kindPicker: @Composable (edgePadding: Dp) -> Unit,
  modifier: Modifier = Modifier,
  focus: DeleteFocus = DeleteFocus(null) {},
  exports: Map<Uuid, ExportState> = emptyMap(),
  listState: LazyListState = rememberLazyListState(),
) {
  val searchFocus = remember { FocusRequester() }
  val emptyLibrary = listing is Listing.Loaded && browse.isLibraryEmpty
  val content = if (emptyLibrary) {
    TopLevelContent.Empty(
      EmptyBlock(
        icon = Res.drawable.ic_menu_book,
        heading = stringResource(Res.string.lorebooks_empty),
        text = stringResource(Res.string.lorebooks_empty_text),
        action = EmptyAction(
          stringResource(Res.string.create),
          Res.drawable.ic_add_20,
          actions.onCreate,
          enabled = true,
        ),
      ),
    )
  } else {
    val nothingPicked = EmptyBlock(
      icon = Res.drawable.ic_menu_book,
      heading = stringResource(Res.string.lorebooks_nothing_picked),
      text = stringResource(Res.string.lorebooks_nothing_picked_text),
    )
    val list = rememberKeyedList(listState)
    val searching = browse.filters.isSearchingOrFiltering
    val hints = when {
      listing !is Listing.Loaded -> null
      browse.openFolder != null -> KeyHints.BrowseInFolder
      else -> KeyHints.Browse
    }
    TopLevelContent.Items(
      nothingPicked,
      TitleControls(
        create = TitleCreate(actions.onCreate, label = Res.string.create, description = Res.string.create_lorebook),
        onNewFolder = actions.browse.onNewFolder.takeIf { listing is Listing.Loaded && !searching },
      ),
      keyHints = hints,
      scroll = list.listState,
    ) {
      LorebookRows(listing, browse, actions, shown, focus, exports, list, searchFocus, searchResults)
    }
  }
  TopLevelScreen(Destination.Library, content, modifier, kindPicker)
}

@Composable
private fun LorebookRows(
  listing: Listing<ListedLorebook>,
  browse: LibraryBrowseState<LorebookSort>,
  actions: LorebooksActions,
  shown: RowsShown,
  focus: DeleteFocus,
  exports: Map<Uuid, ExportState>,
  list: KeyedList,
  searchFocus: FocusRequester,
  searchResults: LazyPagingItems<ListedLorebook>?,
) {
  val inPane = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val density = if (inPane) ListDensity.Pane else ListDensity.Screen
  val atWork = listing.rowsAtWork(StoredLorebookRows, shown.pageInDetail)
  val exported = listing.loaded.orEmpty().mapNotNull { listed -> exports[listed.item.id]?.let { listed to it } }
  val focusModifier = rememberFocusAfterDelete(listing, StoredLorebookRows.identity, focus, list)
  val listModifier = Modifier
    .fillMaxSize()
    .libraryListKeys(browse.openFolder != null, searchFocus, actions.browse.onGoUpFolder)
  val context = LibraryListContext(browse, LorebooksListSpec, density, actions.browse, searchFocus, searchResults)
  val callbacks = LibraryListRowCallbacks(actions.onRetry, actions.onCreate, focusModifier)
  KeyedColumn(list, topLevelListPadding(), listModifier) {
    val rows = LibraryKindRows<LazyListScope, ListedLorebook>(
      notes = {
        rowDeleteNotes(atWork, StoredLorebookRows, actions.rows.onRow)
        lorebookExportNotes(exported, density, actions.rows.export)
      },
      browsed = { loaded ->
        items(loaded.items, key = { it.item.id.toString() }) { listed ->
          LorebookRow(
            listed = listed,
            selected = listed.item.id == shown.selected,
            favourite = listed.item.id in browse.favouriteIds,
            density = density,
            actions = actions.rows,
            export = exports[listed.item.id],
            modifier = Modifier.listMotion(this).then(focusModifier(listed.item.id.toString())),
          )
        }
      },
      found = { listed ->
        LorebookRow(
          listed = listed,
          selected = listed.item.id == shown.selected,
          favourite = listed.item.id in browse.favouriteIds,
          density = density,
          actions = actions.rows,
          export = exports[listed.item.id],
          searchQuery = browse.filters.searchText,
          modifier = Modifier.listMotion(this),
        )
      },
    )
    libraryListBody(listing, context, callbacks, rows)
  }
}

private fun LazyListScope.lorebookExportNotes(
  exported: List<Pair<ListedLorebook, ExportState>>,
  density: ListDensity,
  actions: RowExportActions<ListedLorebook>,
) {
  items(exported, key = { (listed) -> "export-${listed.item.id}" }) { (listed, export) ->
    LorebookExportNote(
      export,
      onExportAgain = { actions.onExport(listed) },
      onDismiss = { actions.onDismiss(listed.item.id) },
      modifier = Modifier.listMotion(this)
        .padding(horizontal = drawnBoxInset(density))
        .padding(bottom = GlorianaTheme.spacing.s8),
    )
  }
}

@Composable
private fun LorebookRow(
  listed: ListedLorebook,
  selected: Boolean,
  favourite: Boolean,
  density: ListDensity,
  actions: LorebookRowActions,
  export: ExportState?,
  modifier: Modifier = Modifier,
  searchQuery: String = "",
) {
  val lorebook = listed.item
  ListRow(
    name = lorebook.name,
    line = RowLine.Plain(listedLine(lorebook.entryCount, lorebook.global, listed.places)),
    onClick = { actions.onOpen(lorebook.id) },
    modifier = modifier,
    selection = if (selected) RowSelection.Selected else RowSelection.Unselected,
    density = density,
    nameMark = {
      FavouriteRowMark(favourite)
      FadingMark(stringResource(Res.string.everywhere_mark), show = lorebook.global)
    },
    trailing = {
      GlorianaMoreMenu(
        stringResource(Res.string.more_for, lorebook.name),
        listOf(
          MenuItem(
            stringResource(Res.string.folder_move_to),
            Res.drawable.ic_drive_file_move,
            onClick = { actions.onMove(listed) },
          ),
          exportMenuItem(export, hasChanges = false) { actions.export.onExport(listed) },
          deleteMenuItem(DefaultDeletion.Allowed, isDefault = false) {
            actions.onRow(StoredLorebookRows.askToDelete(listed))
          },
        ),
      )
    },
    avatar = { RowTile(Res.drawable.ic_menu_book, density) },
    shared = SharedItem.lorebook(lorebook.id),
    searchQuery = searchQuery,
  )
}
