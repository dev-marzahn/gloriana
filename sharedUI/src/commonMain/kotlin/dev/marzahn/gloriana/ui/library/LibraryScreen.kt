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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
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
import dev.marzahn.gloriana.ui.folders.LibraryBrowseActions
import dev.marzahn.gloriana.ui.folders.emptyLibraryContent
import dev.marzahn.gloriana.ui.folders.libraryBrowseActions
import dev.marzahn.gloriana.ui.folders.libraryListKeys
import dev.marzahn.gloriana.ui.files.rememberFilePicker
import dev.marzahn.gloriana.ui.janitor.openJanitorBrowse
import dev.marzahn.gloriana.ui.lists.KeyHints
import dev.marzahn.gloriana.ui.lists.listContentGutter
import dev.marzahn.gloriana.ui.lorebooks.LorebooksLibrary
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.OnReselect
import dev.marzahn.gloriana.ui.navigation.OpenPagesWhileShown
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.TitleControls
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
import dev.marzahn.gloriana.ui.resources.ic_auto_stories
import dev.marzahn.gloriana.ui.resources.ic_person_add
import dev.marzahn.gloriana.ui.resources.library_empty
import dev.marzahn.gloriana.ui.resources.library_empty_text
import dev.marzahn.gloriana.ui.resources.library_kind_characters
import dev.marzahn.gloriana.ui.resources.library_kind_lorebooks
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.library_kind_regex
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
  val browse: LibraryBrowseActions<CharacterSort> = LibraryBrowseActions(),
  val onTile: (Uuid) -> Unit = {},
  val onRetry: () -> Unit = {},
  val imports: LibraryImportActions = LibraryImportActions(),
)

class LibraryImportActions(
  val onChooseFiles: () -> Unit = {},
  val onDismissNote: () -> Unit = {},
  val onAnswerNow: () -> Unit = {},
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
  val charactersScroll = rememberLazyGridState()
  val personasScroll = rememberLazyListState()
  val lorebooksScroll = rememberLazyListState()
  val presetsScroll = rememberLazyListState()
  val regexSetsScroll = rememberLazyListState()
  when (navigator.libraryKind) {
    LibraryKind.Characters -> CharactersLibrary(kindPicker, charactersScroll, modifier)
    LibraryKind.Personas -> PersonasLibrary(kindPicker, personasScroll, modifier)
    LibraryKind.Lorebooks -> LorebooksLibrary(kindPicker, lorebooksScroll, modifier)
    LibraryKind.Presets -> PresetsLibrary(kindPicker, presetsScroll, modifier)
    LibraryKind.RegexSets -> RegexSetsLibrary(kindPicker, regexSetsScroll, modifier)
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
  gridState: LazyGridState,
  modifier: Modifier = Modifier,
  viewModel: LibraryViewModel = koinViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val otherImportRunning by viewModel.otherImportRunning.collectAsStateWithLifecycle()
  val deletePreview by viewModel.folders.deletePreview.collectAsStateWithLifecycle()
  val characterTags by viewModel.characterTags.collectAsStateWithLifecycle()
  val searchResults = viewModel.searches.results.collectAsLazyPagingItems()
  val anyImportRunning by viewModel.anyImportRunning.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val picker = rememberFilePicker(CardFiles, viewModel::import)
  val bulkPickers = rememberBulkLibraryPickers(viewModel::startBulk, navigator)
  val ids: IdFactory = koinInject()
  val sheets = rememberOpenLibrarySheets()
  val shownState = state as? LibraryState.Shown
  val openFolder = shownState?.openFolder

  CharactersLibraryEffects(
    navigator, openFolder, canGoUp = !sheets.showsCharacterSheet,
    onBulkVisibility = { viewModel.onBulk(BulkLibraryAction.Shown(it)) },
    onReselect = viewModel::resetOnReselect,
    onGoUp = { viewModel.folders.goUp() },
    openPagesWhileShown = viewModel::openPagesWhileShown,
  )
  val openCharacter = { id: Uuid -> navigator.pickCharacter(id, folderName = openFolder?.name) }
  val actions = LibraryActions(
    onCreate = { sheets.creating = true },
    browse = libraryBrowseActions(viewModel.folders, viewModel.filters, openFolder, sheets.browse) {
      viewModel.searches.retryWith(searchResults)
    },
    onTile = { id -> if (onWorkbench) openCharacter(id) else sheets.preview(id) },
    onRetry = viewModel::retry,
    imports = LibraryImportActions(
      onChooseFiles = picker::pick,
      onDismissNote = viewModel::dismissNote,
      onAnswerNow = { sheets.creating = false; sheets.closePreview(); viewModel.showQuestion() },
      onOpenBulkImport = { shownState?.bulk?.let { navigator.openBulkImport(it.origin) } },
      onDismissBulkNote = { viewModel.onBulk(BulkLibraryAction.DismissNote) },
    ),
  )
  val selected = (navigator.stack(Destination.Library).lastOrNull() as? CharacterRoute)?.id?.takeIf { onWorkbench }
  LibraryContent(state, modifier, actions, selected, kindPicker, searchResults, gridState)
  val createCallbacks = CreateSheetCallbacks(
    onDismiss = { sheets.creating = false }, onImport = { sheets.creating = false; picker.pick() },
    onImportFolder = { sheets.creating = false; bulkPickers.folder.pick() },
    onImportZip = { sheets.creating = false; bulkPickers.zip.pick() },
    onWrite = { sheets.creating = false; navigator.writeCharacter(ids, openFolder?.id, openFolder?.name) },
    onFromJanitor = { sheets.creating = false; navigator.openJanitorBrowse() },
  )
  CharactersLibrarySheets(
    viewModel.folders, viewModel.filters, characterTags, viewModel::preview, viewModel::answer,
    onAnswerBulk = { viewModel.onBulk(BulkLibraryAction.Answer(it)) }, shownState, sheets,
    otherImportRunning, anyImportRunning, deletePreview != null, createCallbacks,
    onOpenPreview = { id -> sheets.closePreview(); openCharacter(id) },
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
  WhileRootShown(Destination.Library) {
    latestBulkVisibility(true)
    try {
      awaitCancellation()
    } finally {
      latestBulkVisibility(false)
    }
  }
  OnReselect(Destination.Library, onReselect)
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

@Composable
internal fun LibraryContent(
  state: LibraryState,
  modifier: Modifier = Modifier,
  actions: LibraryActions = LibraryActions(),
  selected: Uuid? = null,
  kindPicker: (@Composable (edgePadding: Dp) -> Unit)? = null,
  searchResults: LazyPagingItems<CharacterTile>? = null,
  gridState: LazyGridState = rememberLazyGridState(),
) {
  val searchFocus = remember { FocusRequester() }
  val nothingPicked = EmptyBlock(
    icon = Res.drawable.ic_auto_stories,
    heading = stringResource(Res.string.characters_nothing_picked),
    text = stringResource(Res.string.characters_nothing_picked_text),
  )
  val addCharacter = TitleCreate(actions.onCreate, label = Res.string.add, description = Res.string.create_title)
  val content = when (state) {
    LibraryState.Empty -> emptyLibraryContent(
      icon = Res.drawable.ic_person_add,
      heading = Res.string.library_empty,
      text = Res.string.library_empty_text,
      onCreate = actions.onCreate,
    )
    LibraryState.Loading -> TopLevelContent.Items(
      nothingPicked,
      TitleControls(addCharacter),
      scroll = gridState,
    ) {
      Grid(gridState) { items(SKELETON_TILES) { SkeletonTile() } }
    }
    LibraryState.CouldNotLoad -> TopLevelContent.Items(
      nothingPicked,
      TitleControls(addCharacter),
      scroll = gridState,
    ) {
      val error = stringResource(Res.string.characters_error)
      Grid(gridState) { wide("error") { ErrorNote(error, onRetry = actions.onRetry) } }
    }
    is LibraryState.Shown -> TopLevelContent.Items(
      idle = nothingPicked,
      controls = TitleControls(
        create = addCharacter,
        onNewFolder = actions.browse.onNewFolder.takeIf { !state.filters.isSearchingOrFiltering },
      ),
      keyHints = state.keyHints,
      scroll = gridState,
    ) {
      val gridModifier = Modifier.libraryListKeys(state.openFolder != null, searchFocus, actions.browse.onGoUpFolder)
      Grid(gridState, gridModifier) { metrics ->
        libraryGridHeader(state, metrics, actions, searchFocus)
        if (state.filters.isSearchingOrFiltering && searchResults != null) {
          searchGridContent(state, metrics, actions, selected, searchResults)
        } else {
          browseGridContent(state, metrics, actions, selected)
        }
      }
    }
  }
  TopLevelScreen(Destination.Library, content, modifier, kindPicker)
}

private val LibraryState.Shown.keyHints: KeyHints?
  get() = when {
    openFolder != null -> KeyHints.BrowseInFolder
    tiles.isNotEmpty() || folders.isNotEmpty() -> KeyHints.Browse
    else -> null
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
    contentPadding = PaddingValues(start = margin, end = margin, bottom = margin),
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    verticalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    content(metrics)
  }
}
