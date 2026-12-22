package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.bulkimport.BulkImportOrigin
import dev.marzahn.gloriana.ui.bulkimport.BulkZipFileChoice
import dev.marzahn.gloriana.ui.bulkimport.openBulkImport
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.characters.pickCharacter
import dev.marzahn.gloriana.ui.characters.writeCharacter
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.ErrorNote
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentWidth
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.files.FilePicker
import dev.marzahn.gloriana.ui.files.FilePickerFactory
import dev.marzahn.gloriana.ui.files.FolderPicker
import dev.marzahn.gloriana.ui.files.FolderPickerFactory
import dev.marzahn.gloriana.ui.folders.FolderDialog
import dev.marzahn.gloriana.ui.files.rememberFilePicker
import dev.marzahn.gloriana.ui.janitor.openJanitorBrowse
import dev.marzahn.gloriana.ui.lists.KeyHints
import dev.marzahn.gloriana.ui.lists.listContentGutter
import dev.marzahn.gloriana.ui.lorebooks.LorebooksLibrary
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.OpenPagesWhileShown
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.TitleCreate
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.navigation.WhileRootShown
import dev.marzahn.gloriana.ui.personas.PersonasLibrary
import dev.marzahn.gloriana.ui.presets.PresetsLibrary
import dev.marzahn.gloriana.ui.regexscripts.RegexSetsLibrary
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.characters_error
import dev.marzahn.gloriana.ui.resources.characters_nothing_picked
import dev.marzahn.gloriana.ui.resources.characters_nothing_picked_text
import dev.marzahn.gloriana.ui.resources.create_title
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_auto_stories
import dev.marzahn.gloriana.ui.resources.ic_person_add
import dev.marzahn.gloriana.ui.resources.library_empty
import dev.marzahn.gloriana.ui.resources.library_empty_text
import dev.marzahn.gloriana.ui.resources.library_kind_characters
import dev.marzahn.gloriana.ui.resources.library_kind_lorebooks
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.library_kind_regex
import dev.marzahn.gloriana.ui.state.rememberSavedUuid
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import kotlinx.coroutines.awaitCancellation
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

private const val COLUMNS = 3
private const val SKELETON_TILES = 6
internal val CardFiles = FileChoice.byExtension(listOf("png", "json", "charx"), several = true)

class LibraryActions(
  val onCreate: () -> Unit = {},
  val onNewFolder: () -> Unit = {},
  val onTile: (Uuid) -> Unit = {},
  val onRetry: () -> Unit = {},
  val onChooseFiles: () -> Unit = {},
  val onDismissNote: () -> Unit = {},
  val onAnswerNow: () -> Unit = {},
  val onSearchChange: (String) -> Unit = {},
  val onSort: (CharacterSort) -> Unit = {},
  val onToggleFavourites: () -> Unit = {},
  val onOpenTags: () -> Unit = {},
  val onToggleHasLorebook: () -> Unit = {},
  val onClearFilters: () -> Unit = {},
  val onSearchEverywhere: () -> Unit = {},
  val onRetrySearch: () -> Unit = {},
  val onOpenFolder: (Uuid?) -> Unit = {},
  val onRenameFolder: (Folder) -> Unit = {},
  val onMoveFolder: (Folder) -> Unit = {},
  val onDeleteFolder: (Folder) -> Unit = {},
  val onRetryDeleteFolder: (Folder) -> Unit = {},
  val onGoUpFolder: () -> Unit = {},
  val onOpenBulkImport: () -> Unit = {},
  val onDismissBulkNote: () -> Unit = {},
)

@Composable
fun LibraryScreen(modifier: Modifier = Modifier) {
  val navigator = LocalShellNavigator.current
  val scroll = rememberScrollState()
  val kindPicker = remember(navigator, scroll) {
    movableContentOf { edgePadding: Dp ->
      LibraryKindPicker(navigator.libraryKind, scroll, edgePadding) { navigator.showLibraryKind(it) }
    }
  }
  when (navigator.libraryKind) {
    LibraryKind.Characters -> CharactersLibrary(kindPicker, modifier)
    LibraryKind.Personas -> PersonasLibrary(kindPicker, modifier)
    LibraryKind.Lorebooks -> LorebooksLibrary(kindPicker, modifier)
    LibraryKind.Presets -> PresetsLibrary(kindPicker, modifier)
    LibraryKind.RegexSets -> RegexSetsLibrary(kindPicker, modifier)
  }
}

@Composable
internal fun LibraryKindPicker(
  kind: LibraryKind,
  scrollState: ScrollState,
  edgePadding: Dp,
  onPick: (LibraryKind) -> Unit,
) {
  val segments = LibraryKind.entries.map { Segment(it, stringResource(it.label)) }
  SegmentedControl(
    segments = segments,
    selected = kind,
    onSelect = onPick,
    width = SegmentWidth.FillingWhereItFits,
    scrollState = scrollState,
    edgePadding = edgePadding,
  )
}

private val LibraryKind.label: StringResource
  get() = when (this) {
    LibraryKind.Characters -> Res.string.library_kind_characters
    LibraryKind.Personas -> Res.string.library_kind_personas
    LibraryKind.Lorebooks -> Res.string.library_kind_lorebooks
    LibraryKind.Presets -> Res.string.library_kind_presets
    LibraryKind.RegexSets -> Res.string.library_kind_regex
  }

@Composable
private fun CharactersLibrary(
  kindPicker: @Composable (edgePadding: Dp) -> Unit,
  modifier: Modifier = Modifier,
  viewModel: LibraryViewModel = koinViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val otherImportRunning by viewModel.otherImportRunning.collectAsStateWithLifecycle()
  val deletePreview by viewModel.folders.deletePreview.collectAsStateWithLifecycle()
  val characterTags by viewModel.characterTags.collectAsStateWithLifecycle()
  val searchResults = viewModel.searchResults.collectAsLazyPagingItems()
  val anyImportRunning by viewModel.anyImportRunning.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val picker = rememberFilePicker(CardFiles, viewModel::import)
  val bulkPickers = rememberBulkLibraryPickers(viewModel::startBulk, navigator)
  val ids: IdFactory = koinInject()
  var creating by rememberSaveable { mutableStateOf(false) }
  var previewing by rememberSavedUuid()
  var tagsPickerOpen by rememberSaveable { mutableStateOf(false) }
  var folderDialog by remember { mutableStateOf<FolderDialog?>(null) }
  val shownState = state as? LibraryState.Shown
  val openFolder = shownState?.openFolder

  CharactersLibraryEffects(
    navigator, openFolder, canGoUp = !creating && previewing == null,
    onBulkVisibility = { viewModel.onBulk(BulkLibraryAction.Shown(it)) },
    onReselect = viewModel::resetOnReselect,
    onGoUp = { viewModel.folders.goUp() },
    openPagesWhileShown = viewModel::openPagesWhileShown,
  )
  val actions = libraryActions(
    viewModel, openFolder, onWorkbench,
    onCreate = { creating = true }, onPickFiles = picker::pick, onPreview = { previewing = it },
    onPickCharacter = { navigator.pickCharacter(it, folderName = openFolder?.name) },
    onOpenTags = { tagsPickerOpen = true }, onOpenFolderDialog = { folderDialog = it },
    onAnswerNow = { creating = false; previewing = null; viewModel.showQuestion() },
    onOpenBulkImport = { shownState?.bulk?.let { navigator.openBulkImport(it.origin) } },
    onRetrySearch = { viewModel.searchCount.retryWith(searchResults) },
  )
  val selected = (navigator.stack(Destination.Library).lastOrNull() as? CharacterRoute)?.id?.takeIf { onWorkbench }
  LibraryContent(state, modifier, actions, selected, kindPicker, searchResults)
  val createCallbacks = CreateSheetCallbacks(
    onDismiss = { creating = false }, onImport = { creating = false; picker.pick() },
    onImportFolder = { creating = false; bulkPickers.folder.pick() },
    onImportZip = { creating = false; bulkPickers.zip.pick() },
    onWrite = { creating = false; navigator.writeCharacter(ids, openFolder?.id, openFolder?.name) },
    onFromJanitor = { creating = false; navigator.openJanitorBrowse() },
  )
  val folderCallbacks = FolderOverlayCallbacks(
    onOpenDialog = { folderDialog = it },
    onDismissDialog = { folderDialog = null },
    onDismissTags = { tagsPickerOpen = false },
  )
  CharactersLibrarySheets(
    viewModel.folders, viewModel.filters, characterTags, viewModel::preview, viewModel::answer,
    onAnswerBulk = { viewModel.onBulk(BulkLibraryAction.Answer(it)) }, shownState, creating, previewing,
    otherImportRunning, anyImportRunning, folderDialog, tagsPickerOpen, deletePreview != null, createCallbacks,
    onOpenPreview = { id -> previewing = null; navigator.pickCharacter(id, folderName = openFolder?.name) },
    onDismissPreview = { previewing = null }, folderCallbacks = folderCallbacks,
  )
}

@Composable
private fun CharactersLibraryEffects(
  navigator: ShellNavigator,
  openFolder: Folder?,
  canGoUp: Boolean,
  onBulkVisibility: (Boolean) -> Unit,
  onReselect: () -> Unit,
  onGoUp: () -> Unit,
  openPagesWhileShown: suspend ((Uuid) -> Unit) -> Nothing,
) {
  val latestBulkVisibility by rememberUpdatedState(onBulkVisibility)
  val latestReselect by rememberUpdatedState(onReselect)
  WhileRootShown(Destination.Library) {
    latestBulkVisibility(true)
    try {
      awaitCancellation()
    } finally {
      latestBulkVisibility(false)
    }
  }
  LaunchedEffect(navigator.reselections) {
    if (navigator.reselections > 0 && navigator.current == Destination.Library) latestReselect()
  }
  NavigationBackHandler(
    rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = openFolder != null && navigator.atRoot && canGoUp,
    onBackCompleted = onGoUp,
  )
  OpenPagesWhileShown(Destination.Library, openPagesWhileShown) {
    navigator.pickCharacter(it, folderName = openFolder?.name)
  }
}

@Composable
private fun rememberBulkLibraryPickers(
  startBulk: (BulkImportSource) -> Boolean,
  navigator: ShellNavigator,
): BulkLibraryPickers {
  val folder = koinInject<FolderPickerFactory>().rememberPicker { picked ->
    if (startBulk(BulkImportSource.Folder(picked))) {
      navigator.openBulkImport(BulkImportOrigin.Library)
    }
  }
  val zip = koinInject<FilePickerFactory>().rememberPicker(BulkZipFileChoice) { files ->
    files.firstOrNull()?.let { picked ->
      if (startBulk(BulkImportSource.Zip(picked))) {
        navigator.openBulkImport(BulkImportOrigin.Library)
      }
    }
  }
  return BulkLibraryPickers(folder, zip)
}

private class BulkLibraryPickers(val folder: FolderPicker, val zip: FilePicker)

private fun libraryActions(
  viewModel: LibraryViewModel,
  openFolder: Folder?,
  onWorkbench: Boolean,
  onCreate: () -> Unit,
  onPickFiles: () -> Unit,
  onPreview: (Uuid) -> Unit,
  onPickCharacter: (Uuid) -> Unit,
  onOpenTags: () -> Unit,
  onOpenFolderDialog: (FolderDialog) -> Unit,
  onAnswerNow: () -> Unit,
  onOpenBulkImport: () -> Unit,
  onRetrySearch: () -> Unit,
) = LibraryActions(
  onCreate = onCreate,
  onNewFolder = {
    viewModel.folders.clearError()
    onOpenFolderDialog(FolderDialog.New(parent = openFolder))
  },
  onTile = { id -> if (onWorkbench) onPickCharacter(id) else onPreview(id) },
  onRetry = viewModel::retry,
  onChooseFiles = onPickFiles,
  onDismissNote = viewModel::dismissNote,
  onAnswerNow = onAnswerNow,
  onSearchChange = viewModel.filters::setSearchText,
  onSort = viewModel.filters::setSort,
  onToggleFavourites = viewModel.filters::toggleFavourites,
  onOpenTags = onOpenTags,
  onToggleHasLorebook = viewModel.lorebookFilter::toggle,
  onClearFilters = viewModel.filters::clearFilters,
  onSearchEverywhere = { viewModel.folders.open(null) },
  onRetrySearch = onRetrySearch,
  onOpenFolder = viewModel.folders::open,
  onRenameFolder = { folder ->
    viewModel.folders.clearError()
    onOpenFolderDialog(FolderDialog.Rename(folder))
  },
  onMoveFolder = { folder -> onOpenFolderDialog(FolderDialog.MoveFolder(folder)) },
  onDeleteFolder = viewModel.folders::requestDelete,
  onRetryDeleteFolder = viewModel.folders::requestDelete,
  onGoUpFolder = { viewModel.folders.goUp() },
  onOpenBulkImport = onOpenBulkImport,
  onDismissBulkNote = { viewModel.onBulk(BulkLibraryAction.DismissNote) },
)

@Composable
internal fun LibraryContent(
  state: LibraryState,
  modifier: Modifier = Modifier,
  actions: LibraryActions = LibraryActions(),
  selected: Uuid? = null,
  kindPicker: (@Composable (edgePadding: Dp) -> Unit)? = null,
  searchResults: LazyPagingItems<CharacterTile>? = null,
) {
  val searchFocus = remember { FocusRequester() }
  val nothingPicked = EmptyBlock(
    icon = Res.drawable.ic_auto_stories,
    heading = stringResource(Res.string.characters_nothing_picked),
    text = stringResource(Res.string.characters_nothing_picked_text),
  )
  val addCharacter = TitleCreate(actions.onCreate, label = Res.string.add, description = Res.string.create_title)
  val gridState = rememberLazyGridState()
  val content = when (state) {
    LibraryState.Empty -> TopLevelContent.Empty(
      EmptyBlock(
        icon = Res.drawable.ic_person_add,
        heading = stringResource(Res.string.library_empty),
        text = stringResource(Res.string.library_empty_text),
        action = EmptyAction(
          stringResource(Res.string.add),
          Res.drawable.ic_add_20,
          actions.onCreate,
          enabled = true,
        ),
      ),
    )
    LibraryState.Loading -> TopLevelContent.Items(
      nothingPicked,
      create = addCharacter,
      scroll = gridState,
    ) {
      Grid(gridState) { items(SKELETON_TILES) { SkeletonTile() } }
    }
    LibraryState.CouldNotLoad -> TopLevelContent.Items(
      nothingPicked,
      create = addCharacter,
      scroll = gridState,
    ) {
      val error = stringResource(Res.string.characters_error)
      Grid(gridState) { wide("error") { ErrorNote(error, onRetry = actions.onRetry) } }
    }
    is LibraryState.Shown -> shownTopLevelContent(
      state,
      nothingPicked,
      addCharacter,
      actions,
      selected,
      gridState,
      searchFocus,
      searchResults,
    )
  }
  TopLevelScreen(Destination.Library, content, modifier, kindPicker)
}

private fun shownTopLevelContent(
  state: LibraryState.Shown,
  nothingPicked: EmptyBlock,
  create: TitleCreate,
  actions: LibraryActions,
  selected: Uuid?,
  gridState: LazyGridState,
  searchFocus: FocusRequester,
  searchResults: LazyPagingItems<CharacterTile>?,
): TopLevelContent.Items {
  val searching = state.filters.isSearchingOrFiltering
  val hints = when {
    state.openFolder != null -> KeyHints.BrowseInFolder
    state.tiles.isNotEmpty() || state.folders.isNotEmpty() -> KeyHints.Browse
    else -> null
  }
  return TopLevelContent.Items(
    idle = nothingPicked,
    create = create,
    onNewFolder = actions.onNewFolder.takeIf { !searching },
    keyHints = hints,
    scroll = gridState,
  ) {
    val gridModifier = Modifier.onKeyEvent { event ->
      if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
      when (event.key) {
        Key.Slash -> true.also { searchFocus.requestFocus() }
        Key.Backspace -> (state.openFolder != null).also { if (it) actions.onGoUpFolder() }
        else -> false
      }
    }
    Grid(gridState, gridModifier) { metrics ->
      shownLibraryGrid(state, metrics, actions, selected, searchFocus, searchResults)
    }
  }
}

@Composable
private fun Grid(
  state: LazyGridState,
  modifier: Modifier = Modifier,
  content: LazyGridScope.(TileMetrics) -> Unit,
) {
  val inPane = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val spacing = GlorianaTheme.spacing
  val metrics = if (inPane) PaneTile else PhoneTile
  val margin = listContentGutter(inPane)
  LazyVerticalGrid(
    columns = GridCells.Fixed(COLUMNS),
    modifier = modifier.fillMaxSize(),
    state = state,
    contentPadding = PaddingValues(
      start = margin,
      end = margin,
      bottom = margin,
      top = if (inPane) margin + spacing.s8 else spacing.s8,
    ),
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    verticalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    content(metrics)
  }
}
