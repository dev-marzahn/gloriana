package dev.marzahn.gloriana.ui.personas

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.paging.compose.LazyPagingItems
import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.components.Avatar
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.components.markedDefaultId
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
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.ReorderRow
import dev.marzahn.gloriana.ui.lists.ReorderableColumn
import dev.marzahn.gloriana.ui.lists.ReorderableList
import dev.marzahn.gloriana.ui.lists.ReorderableListScope
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.lists.RowDeleteQuestions
import dev.marzahn.gloriana.ui.lists.RowIdentity
import dev.marzahn.gloriana.ui.lists.RowState
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.lists.StoredRows
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.lists.deleteMenuItem
import dev.marzahn.gloriana.ui.lists.loaded
import dev.marzahn.gloriana.ui.lists.makeDefaultMenuItem
import dev.marzahn.gloriana.ui.lists.rememberFocusAfterDelete
import dev.marzahn.gloriana.ui.lists.rememberReorderableList
import dev.marzahn.gloriana.ui.lists.rowWorkNotes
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
import dev.marzahn.gloriana.ui.resources.create_persona
import dev.marzahn.gloriana.ui.resources.folder_move_to
import dev.marzahn.gloriana.ui.resources.ic_drive_file_move
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.personas_nothing_picked
import dev.marzahn.gloriana.ui.resources.personas_nothing_picked_text
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

@Composable
fun PersonasLibrary(
  kindPicker: @Composable (edgePadding: Dp) -> Unit,
  listState: LazyListState,
  modifier: Modifier = Modifier,
) {
  val viewModel: PersonasViewModel = koinViewModel()
  val navigator = LocalShellNavigator.current
  val ids: IdFactory = koinInject()
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val shown = RowsShown(navigator.shownPersona(), navigator.personaPageInDetail()).onlyOnWorkbench(onWorkbench)
  LibraryListHost(viewModel, PersonasFolderCopy) { host ->
    val openFolder = host.browse.openFolder
    val actions = PersonasActions(
      onCreate = { navigator.createPersona(ids, openFolder?.id, openFolder?.name) },
      onOpen = { id -> navigator.pickPersona(id, folderName = openFolder?.name) },
      onRetry = viewModel::retry,
      onRow = viewModel.onStored::on,
      onMovePersona = { item ->
        host.onOpenDialog(FolderDialog.MoveItem(FolderMoveItem(item.id, item.persona.fields.name), openFolder?.id))
      },
      browse = host.browseActions,
    )
    PersonasContent(
      host.listing, host.browse, host.searchResults, actions, shown, kindPicker, viewModel.moves, modifier, host.focus,
      listState,
    )
    RowDeleteQuestions(host.listing.rowsAtWork(StoredPersonas, shown.pageInDetail), StoredPersonas, actions.onRow)
  }
}

private val StoredPersonas = StoredRows(
  RowIdentity<PersonaItem>(PersonaItem::id) { it.persona.fields.name },
  PersonaDeletion,
) { item, work, onConfirm, onDismiss ->
  PersonaDeleteQuestion(work, item.persona.fields.name, onConfirm, onDismiss)
}

@Composable
internal fun PersonasContent(
  listing: Listing<PersonaItem>,
  browse: LibraryBrowseState<PersonaSort>,
  searchResults: LazyPagingItems<PersonaItem>?,
  actions: PersonasActions,
  shown: RowsShown,
  kindPicker: @Composable (edgePadding: Dp) -> Unit,
  moves: UserOrderMoves<*>,
  modifier: Modifier = Modifier,
  focus: DeleteFocus = DeleteFocus(null) {},
  listState: LazyListState = rememberLazyListState(),
) {
  val searchFocus = remember { FocusRequester() }
  val nothingPicked = EmptyBlock(
    icon = Res.drawable.ic_person,
    heading = stringResource(Res.string.personas_nothing_picked),
    text = stringResource(Res.string.personas_nothing_picked_text),
  )
  val personas = listing.loaded.orEmpty()
  val searching = browse.filters.isSearchingOrFiltering
  val list = rememberReorderableList(moves, listState, Uuid::toString)
  val canReorder = !searching && browse.filters.sort == PersonaSort.YourOrder
  val reorder = if (canReorder) list.control(stringResource(Res.string.library_kind_personas), personas.size) else null
  val hints = when {
    list.active -> list.keyHints(hasItems = personas.isNotEmpty())
    browse.openFolder != null -> KeyHints.BrowseInFolder
    else -> list.keyHints(hasItems = personas.isNotEmpty() || browse.folders.isNotEmpty())
  }
  val content = TopLevelContent.Items(
    nothingPicked,
    TitleControls(
      create = TitleCreate(actions.onCreate, label = Res.string.create, description = Res.string.create_persona),
      onNewFolder = actions.browse.onNewFolder.takeIf { !searching && !list.active },
      reorder = reorder,
    ),
    keyHints = hints,
    scroll = list.listState,
  ) {
    PersonaRows(listing, browse, actions, shown, focus, list, searchFocus, searchResults)
  }
  TopLevelScreen(Destination.Library, content, modifier, kindPicker)
}

@Composable
private fun PersonaRows(
  listing: Listing<PersonaItem>,
  browse: LibraryBrowseState<PersonaSort>,
  actions: PersonasActions,
  shown: RowsShown,
  focus: DeleteFocus,
  list: ReorderableList,
  searchFocus: FocusRequester,
  searchResults: LazyPagingItems<PersonaItem>?,
) {
  val inPane = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val density = if (inPane) ListDensity.Pane else ListDensity.Screen
  val focusModifier = rememberFocusAfterDelete(listing, StoredPersonas.identity, focus, list)
  val personas = listing.loaded.orEmpty()
  val listModifier = Modifier
    .fillMaxSize()
    .libraryListKeys(browse.openFolder != null, searchFocus, actions.browse.onGoUpFolder)
  val context = LibraryListContext(browse, PersonasListSpec, density, actions.browse, searchFocus, searchResults)
  val loadedListing = listing as? Listing.Loaded
  val defaultId = loadedListing?.defaultId
  val markedDefaultId = loadedListing?.items?.markedDefaultId(defaultId, PersonaItem::id) { it.persona.fields.name }
  ReorderableColumn(list, personas, StoredPersonas.identity, topLevelListPadding(), listModifier) {
    val callbacks = LibraryListRowCallbacks(actions.onRetry, actions.onCreate, focusModifier, showAddRow = !reordering)
    val rows = LibraryKindRows<ReorderableListScope<PersonaItem>, PersonaItem>(
      notes = { loaded ->
        rowWorkNotes(loaded.rowsAtWork(StoredPersonas, shown.pageInDetail), StoredPersonas, actions.onRow)
      },
      browsed = { loaded ->
        reorderableRows { item, row ->
          PersonaRow(
            item,
            RowState(item.id == loaded.defaultId, item.id == markedDefaultId, item.id == shown.selected),
            density = density,
            row = row,
            actions = actions,
            modifier = row.modifier.then(focusModifier(item.id.toString())),
          )
        }
      },
      found = { item ->
        val showDefault = item.id == (
          markedDefaultId ?: listOf(item).markedDefaultId(defaultId, PersonaItem::id) { it.persona.fields.name }
        )
        PersonaSearchRow(
          item = item,
          state = RowState(item.id == defaultId, showDefault, item.id == shown.selected),
          density = density,
          actions = actions,
          searchQuery = browse.filters.searchText,
          modifier = Modifier.listMotion(this),
        )
      },
    )
    libraryListBody(listing, context, callbacks, rows)
  }
}

@Composable
private fun PersonaRow(
  item: PersonaItem,
  state: RowState,
  density: ListDensity,
  row: ReorderRow,
  actions: PersonasActions,
  modifier: Modifier = Modifier,
) {
  PersonaRowView(
    item = item,
    state = state,
    density = density,
    onClick = row.onClick { actions.onOpen(item.id) },
    trailing = row.trailing { PersonaRowMenu(item, state, actions) },
    avatar = row.avatar { PersonaAvatar(item, density) },
    modifier = modifier,
  )
}

@Composable
private fun PersonaSearchRow(
  item: PersonaItem,
  state: RowState,
  density: ListDensity,
  actions: PersonasActions,
  searchQuery: String,
  modifier: Modifier = Modifier,
) {
  PersonaRowView(
    item = item,
    state = state,
    density = density,
    onClick = { actions.onOpen(item.id) },
    trailing = { PersonaRowMenu(item, state, actions) },
    avatar = { PersonaAvatar(item, density) },
    modifier = modifier,
    searchQuery = searchQuery,
  )
}

@Composable
private fun PersonaRowView(
  item: PersonaItem,
  state: RowState,
  density: ListDensity,
  onClick: (() -> Unit)?,
  trailing: (@Composable () -> Unit)?,
  avatar: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  searchQuery: String = "",
) {
  val fields = item.persona.fields
  ListRow(
    name = fields.name,
    line = fields.personaLabel.takeIf { it.isNotBlank() }?.let(RowLine::Plain),
    onClick = onClick,
    modifier = modifier,
    selection = state.selection,
    density = density,
    nameMark = {
      FavouriteRowMark(item.favourite)
      DefaultMark(state.showDefaultMark)
    },
    trailing = trailing,
    avatar = avatar,
    shared = SharedItem.persona(item.id),
    searchQuery = searchQuery,
  )
}

@Composable
private fun PersonaAvatar(item: PersonaItem, density: ListDensity) {
  Avatar(
    item.id,
    item.persona.fields.name,
    if (density == ListDensity.Pane) AvatarSize.ListPane else AvatarSize.List,
    avatarPath = item.avatarPath,
  )
}

@Composable
private fun PersonaRowMenu(item: PersonaItem, state: RowState, actions: PersonasActions) {
  val name = item.persona.fields.name
  GlorianaMoreMenu(
    stringResource(Res.string.more_for, name),
    listOfNotNull(
      makeDefaultMenuItem(state.isDefault) { actions.onRow(RowAction.MakeDefault(item.id, name)) },
      MenuItem(
        stringResource(Res.string.folder_move_to),
        Res.drawable.ic_drive_file_move,
        onClick = { actions.onMovePersona(item) },
      ),
      deleteMenuItem(PersonaDeletion, state.isDefault) { actions.onRow(RowAction.AskToDelete(item.id)) },
    ),
  )
}
