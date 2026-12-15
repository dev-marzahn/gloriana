package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.characters.CharacterRoute
import dev.marzahn.gloriana.ui.components.FullScreenAvatar
import dev.marzahn.gloriana.ui.characters.pickCharacter
import dev.marzahn.gloriana.ui.characters.writeCharacter
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.ErrorNote
import dev.marzahn.gloriana.ui.components.InfoBox
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentWidth
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.files.rememberFilePicker
import dev.marzahn.gloriana.ui.janitor.openJanitorBrowse
import dev.marzahn.gloriana.ui.lists.KeyHints
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.lorebooks.LorebooksLibrary
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.OpenPagesWhileShown
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.personas.PersonasLibrary
import dev.marzahn.gloriana.ui.presets.PresetsLibrary
import dev.marzahn.gloriana.ui.regexscripts.RegexSetsLibrary
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.characters_error
import dev.marzahn.gloriana.ui.resources.characters_nothing_picked
import dev.marzahn.gloriana.ui.resources.characters_nothing_picked_text
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_auto_stories
import dev.marzahn.gloriana.ui.resources.ic_person_add
import dev.marzahn.gloriana.ui.resources.ic_warning
import dev.marzahn.gloriana.ui.resources.import_background_refused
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
  val onTile: (Uuid) -> Unit = {},
  val onRetry: () -> Unit = {},
  val onChooseFiles: () -> Unit = {},
  val onDismissNote: () -> Unit = {},
  val onAnswerNow: () -> Unit = {},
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
  val navigator = LocalShellNavigator.current
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val picker = rememberFilePicker(CardFiles, viewModel::import)
  val ids: IdFactory = koinInject()
  var creating by rememberSaveable { mutableStateOf(false) }
  var previewing by rememberSavedUuid()
  var enlarged by rememberSaveable { mutableStateOf(false) }
  OpenPagesWhileShown(Destination.Library, viewModel::openPagesWhileShown) { navigator.pickCharacter(it) }
  val actions = LibraryActions(
    onCreate = { creating = true },
    onTile = { id -> if (onWorkbench) navigator.pickCharacter(id) else previewing = id },
    onRetry = viewModel::retry,
    onChooseFiles = picker::pick,
    onDismissNote = viewModel::dismissNote,
    onAnswerNow = {
      creating = false
      previewing = null
      viewModel.showQuestion()
    },
  )
  val selected = (navigator.stack(Destination.Library).lastOrNull() as? CharacterRoute)?.id?.takeIf { onWorkbench }
  LibraryContent(state, modifier, actions, selected, kindPicker)
  if (creating) {
    CreateSheet(
      onImport = { creating = false; picker.pick() },
      onWrite = { creating = false; navigator.writeCharacter(ids) },
      onFromJanitor = { creating = false; navigator.openJanitorBrowse() },
      onDismiss = { creating = false },
      importDisabled = otherImportRunning,
    )
  }
  previewing?.let { id ->
    val openPage = { previewing = null; navigator.pickCharacter(id) }
    val preview by remember(id) { viewModel.preview(id) }.collectAsState(null)
    when (val read = preview) {
      null -> Unit
      PreviewRead.Unreadable -> LaunchedEffect(id) { openPage() }
      is PreviewRead.Shown -> {
        val shown = read.preview
        PreviewSheet(shown, onOpen = openPage, onAvatar = { enlarged = true }, onDismiss = { previewing = null })
        val path = shown.avatarPath
        if (enlarged && path != null) FullScreenAvatar(shown.name, path) { enlarged = false }
      }
    }
  }
  val noSheetOpen = !creating && previewing == null
  val question = (state as? LibraryState.Shown)?.imports?.question?.takeIf { it.showing && noSheetOpen }
  if (question != null) AlreadyInLibrarySheet(question.question, viewModel::answer)
}

@Composable
internal fun LibraryContent(
  state: LibraryState,
  modifier: Modifier = Modifier,
  actions: LibraryActions = LibraryActions(),
  selected: Uuid? = null,
  kindPicker: (@Composable (edgePadding: Dp) -> Unit)? = null,
) {
  val nothingPicked = EmptyBlock(
    icon = Res.drawable.ic_auto_stories,
    heading = stringResource(Res.string.characters_nothing_picked),
    text = stringResource(Res.string.characters_nothing_picked_text),
  )
  val gridState = rememberLazyGridState()
  val content = when (state) {
    LibraryState.Empty -> TopLevelContent.Empty(
      EmptyBlock(
        icon = Res.drawable.ic_person_add,
        heading = stringResource(Res.string.library_empty),
        text = stringResource(Res.string.library_empty_text),
        action = EmptyAction(
          stringResource(Res.string.create),
          Res.drawable.ic_add_20,
          actions.onCreate,
          enabled = true,
        ),
      ),
    )
    LibraryState.Loading -> TopLevelContent.Items(
      nothingPicked,
      onCreate = actions.onCreate,
      scroll = gridState,
    ) {
      Grid(gridState) { skeletons() }
    }
    LibraryState.CouldNotLoad -> TopLevelContent.Items(
      nothingPicked,
      onCreate = actions.onCreate,
      scroll = gridState,
    ) {
      val error = stringResource(Res.string.characters_error)
      Grid(gridState) { wide("error") { ErrorNote(error, onRetry = actions.onRetry) } }
    }
    is LibraryState.Shown -> TopLevelContent.Items(
      nothingPicked,
      onCreate = actions.onCreate,
      keyHints = KeyHints.Browse.takeIf { state.tiles.isNotEmpty() },
      scroll = gridState,
    ) {
      Grid(gridState) { metrics -> shown(state, metrics, actions, selected) }
    }
  }
  TopLevelScreen(Destination.Library, content, modifier, kindPicker)
}

@Composable
@ReadOnlyComposable
private fun gridMargin(): Dp =
  if (GlorianaTheme.widthClass.navigation == Navigation.Workbench) GlorianaTheme.spacing.s8 else GlorianaTheme.gutter

@Composable
private fun Grid(state: LazyGridState, content: LazyGridScope.(TileMetrics) -> Unit) {
  val inPane = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val spacing = GlorianaTheme.spacing
  val metrics = if (inPane) PaneTile else PhoneTile
  val margin = gridMargin()
  LazyVerticalGrid(
    columns = GridCells.Fixed(COLUMNS),
    modifier = Modifier.fillMaxSize(),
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

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) {
  item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

private fun LazyGridScope.skeletons() {
  items(SKELETON_TILES) { SkeletonTile() }
}

private fun LazyGridScope.shown(
  state: LibraryState.Shown,
  metrics: TileMetrics,
  actions: LibraryActions,
  selected: Uuid?,
) {
  state.imports.note?.let { note ->
    wide("note") {
      ImportNoteCard(note, actions.onChooseFiles, actions.onDismissNote, importDisabled = state.otherImportRunning)
    }
  }
  if (state.importRefused) {
    wide("refused") {
      InfoBox(Res.drawable.ic_warning, Res.string.import_background_refused, liveRegion = LiveRegionMode.Polite)
    }
  }
  items(state.imports.running, key = { "running-${it.key}" }) { file ->
    RunningTileView(file, metrics, actions.onAnswerNow, Modifier.animateItem(fadeOutSpec = null))
  }
  items(state.tiles, key = { it.id.toString() }) { tile ->
    CharacterTileView(tile, tile.id == selected, metrics, { actions.onTile(tile.id) }, Modifier.animateItem())
  }
  if (state.tiles.isNotEmpty()) item(key = "create") { CreateTile(actions.onCreate, Modifier.animateItem()) }
}
