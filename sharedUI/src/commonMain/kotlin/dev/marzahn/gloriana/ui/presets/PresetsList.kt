package dev.marzahn.gloriana.ui.presets

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.presets.PresetImportFailure
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.AddRowSize
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.components.markedDefaultId
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.files.FilePickerFactory
import dev.marzahn.gloriana.ui.files.GatedImportButton
import dev.marzahn.gloriana.ui.folders.FolderBar
import dev.marzahn.gloriana.ui.folders.FolderDialog
import dev.marzahn.gloriana.ui.folders.FolderDialogCallbacks
import dev.marzahn.gloriana.ui.folders.FolderListRow
import dev.marzahn.gloriana.ui.folders.FolderMoveItem
import dev.marzahn.gloriana.ui.folders.FolderOverlays
import dev.marzahn.gloriana.ui.lists.ADD_ROW_KEY
import dev.marzahn.gloriana.ui.lists.DeleteFocus
import dev.marzahn.gloriana.ui.lists.KeyHints
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.ReorderRow
import dev.marzahn.gloriana.ui.lists.ReorderableColumn
import dev.marzahn.gloriana.ui.lists.ReorderableList
import dev.marzahn.gloriana.ui.lists.ReorderableListScope
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.lists.RowDeleteQuestions
import dev.marzahn.gloriana.ui.lists.RowIdentity
import dev.marzahn.gloriana.ui.lists.RowSkeletons
import dev.marzahn.gloriana.ui.lists.RowState
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.lists.StoredRows
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.lists.deleteMenuItem
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.lists.loaded
import dev.marzahn.gloriana.ui.lists.makeDefaultMenuItem
import dev.marzahn.gloriana.ui.lists.rememberFocusAfterDelete
import dev.marzahn.gloriana.ui.lists.rememberReorderableList
import dev.marzahn.gloriana.ui.lists.rowWorkNotes
import dev.marzahn.gloriana.ui.lists.rowsAtWork
import dev.marzahn.gloriana.ui.lists.topLevelListPadding
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.OpenPagesWhileShown
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.TitleCreate
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.choose_another_file
import dev.marzahn.gloriana.ui.resources.create_preset
import dev.marzahn.gloriana.ui.resources.folder_all_presets
import dev.marzahn.gloriana.ui.resources.folder_delete_failed_detail
import dev.marzahn.gloriana.ui.resources.folder_delete_failed_headline
import dev.marzahn.gloriana.ui.resources.folder_empty_presets
import dev.marzahn.gloriana.ui.resources.folder_move_to
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_draft
import dev.marzahn.gloriana.ui.resources.ic_drive_file_move
import dev.marzahn.gloriana.ui.resources.ic_file_open
import dev.marzahn.gloriana.ui.resources.ic_view_list
import dev.marzahn.gloriana.ui.resources.import_importing
import dev.marzahn.gloriana.ui.resources.import_waiting
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.preset_entries_on
import dev.marzahn.gloriana.ui.resources.preset_import_not_a_preset
import dev.marzahn.gloriana.ui.resources.preset_import_not_a_preset_detail
import dev.marzahn.gloriana.ui.resources.preset_import_too_large
import dev.marzahn.gloriana.ui.resources.presets_empty
import dev.marzahn.gloriana.ui.resources.presets_empty_text
import dev.marzahn.gloriana.ui.resources.presets_error
import dev.marzahn.gloriana.ui.resources.presets_error_detail
import dev.marzahn.gloriana.ui.resources.presets_nothing_picked
import dev.marzahn.gloriana.ui.resources.presets_nothing_picked_text
import dev.marzahn.gloriana.ui.resources.reason_cant_open
import dev.marzahn.gloriana.ui.resources.reason_cant_open_detail
import dev.marzahn.gloriana.ui.resources.reason_damaged_json
import dev.marzahn.gloriana.ui.resources.reason_not_saved
import dev.marzahn.gloriana.ui.resources.reason_not_saved_detail
import dev.marzahn.gloriana.ui.resources.reason_storage_full
import dev.marzahn.gloriana.ui.resources.reason_storage_full_detail
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

private val PresetFiles = FileChoice.byExtension(listOf("json"), several = false)

class PresetsActions(
  val onCreate: () -> Unit = {},
  val onNewFolder: () -> Unit = {},
  val onImport: () -> Unit = {},
  val onOpen: (Uuid) -> Unit = {},
  val onRetry: () -> Unit = {},
  val onDismissFailure: (ImportFailureNote) -> Unit = {},
  val onRow: (RowAction) -> Unit = {},
  val onMovePreset: (PresetSummary) -> Unit = {},
  val onOpenFolder: (Uuid?) -> Unit = {},
  val onRenameFolder: (Folder) -> Unit = {},
  val onMoveFolder: (Folder) -> Unit = {},
  val onDeleteFolder: (Folder) -> Unit = {},
  val onRetryDeleteFolder: (Folder) -> Unit = {},
  val onGoUpFolder: () -> Unit = {},
)

@Composable
fun PresetsLibrary(kindPicker: @Composable (edgePadding: Dp) -> Unit, modifier: Modifier = Modifier) {
  val viewModel: PresetsViewModel = koinViewModel()
  val state by viewModel.state.collectAsStateWithLifecycle()
  val deletePreview by viewModel.folders.deletePreview.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val ids: IdFactory = koinInject()
  val pickerFactory: FilePickerFactory = koinInject()
  val picker = pickerFactory.rememberPicker(PresetFiles) { files -> files.firstOrNull()?.let(viewModel::import) }
  var creating by rememberSaveable { mutableStateOf(false) }
  var folderDialog by remember { mutableStateOf<FolderDialog?>(null) }
  val openFolder = state.openFolder

  LaunchedEffect(navigator.reselections) {
    if (navigator.reselections > 0 && navigator.current == Destination.Library) viewModel.resetOnReselect()
  }
  val backEnabled = openFolder != null && navigator.atRoot && !creating &&
    folderDialog == null && deletePreview == null
  NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), isBackEnabled = backEnabled) {
    viewModel.folders.goUp()
  }
  OpenPagesWhileShown(Destination.Library, viewModel::openPagesWhileShown, navigator::pickPreset)
  val actions = presetsActions(
    viewModel, openFolder, picker::pick,
    onCreate = { creating = true },
    onOpen = navigator::pickPreset,
    onDialog = { folderDialog = it },
  )
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val deleted by viewModel.lastDeleted.collectAsStateWithLifecycle()
  val focus = DeleteFocus(deleted, viewModel::focused)
  val shown = RowsShown(navigator.shownPreset(), navigator.presetPageInDetail()).onlyOnWorkbench(onWorkbench)
  PresetsContent(state, actions, shown, kindPicker, viewModel.moves, modifier, focus)
  if (creating) {
    CreatePresetSheet(
      onImport = { creating = false; picker.pick() },
      onFromDefaults = { creating = false; navigator.createPreset(ids, openFolder?.id) },
      onDismiss = { creating = false },
      importDisabled = state.otherImportRunning,
    )
  }
  FolderOverlays(
    folders = viewModel.folders,
    dialog = folderDialog,
    callbacks = FolderDialogCallbacks(
      onOpenNewFromMoveFolder = { viewModel.folders.clearError(); folderDialog = FolderDialog.New(null, it) },
      onOpenNewFromMoveItem = {
        viewModel.folders.clearError()
        folderDialog = FolderDialog.New(null, thenMoveItem = it)
      },
      onDismiss = { folderDialog = null },
    ),
  )
  RowDeleteQuestions(state.listing.rowsAtWork(StoredPresets, shown.pageInDetail), StoredPresets, actions.onRow)
  state.imports.offer?.let { offer ->
    SamplerOfferSheet(offer, onPick = viewModel::pick, onCopy = viewModel::copy, onDecline = viewModel::decline)
  }
}

private fun presetsActions(
  viewModel: PresetsViewModel,
  openFolder: Folder?,
  onImport: () -> Unit,
  onCreate: () -> Unit,
  onOpen: (Uuid) -> Unit,
  onDialog: (FolderDialog) -> Unit,
) = PresetsActions(
  onCreate = onCreate,
  onNewFolder = {
    viewModel.folders.clearError()
    onDialog(FolderDialog.New(parent = openFolder))
  },
  onImport = onImport,
  onOpen = onOpen,
  onRetry = viewModel::retry,
  onDismissFailure = viewModel::dismissFailure,
  onRow = viewModel.onStored::on,
  onMovePreset = { onDialog(FolderDialog.MoveItem(FolderMoveItem(it.id, it.name), openFolder?.id)) },
  onOpenFolder = viewModel.folders::open,
  onRenameFolder = { folder ->
    viewModel.folders.clearError()
    onDialog(FolderDialog.Rename(folder))
  },
  onMoveFolder = { folder -> onDialog(FolderDialog.MoveFolder(folder)) },
  onDeleteFolder = viewModel.folders::requestDelete,
  onRetryDeleteFolder = viewModel.folders::requestDelete,
  onGoUpFolder = { viewModel.folders.goUp() },
)

@Composable
internal fun PresetsContent(
  state: PresetsState,
  actions: PresetsActions,
  shown: RowsShown,
  kindPicker: @Composable (edgePadding: Dp) -> Unit,
  moves: UserOrderMoves<*>,
  modifier: Modifier = Modifier,
  focus: DeleteFocus = DeleteFocus(null) {},
) {
  val list = rememberReorderableList(moves, Uuid::toString)
  val content = if (state.isEmpty) {
    TopLevelContent.Empty(
      EmptyBlock(
        icon = Res.drawable.ic_view_list,
        heading = stringResource(Res.string.presets_empty),
        text = stringResource(Res.string.presets_empty_text),
        action = EmptyAction(
          stringResource(Res.string.add),
          Res.drawable.ic_add_20,
          actions.onCreate,
          enabled = true,
        ),
      ),
    )
  } else {
    val nothingPicked = EmptyBlock(
      icon = Res.drawable.ic_view_list,
      heading = stringResource(Res.string.presets_nothing_picked),
      text = stringResource(Res.string.presets_nothing_picked_text),
    )
    val presets = state.listing.loaded.orEmpty()
    val reorder = list.control(stringResource(Res.string.library_kind_presets), presets.size)
    val keyHints = when {
      list.active -> list.keyHints(hasItems = true)
      state.openFolder != null -> KeyHints.BrowseInFolder
      else -> list.keyHints(hasItems = presets.isNotEmpty() || state.folders.isNotEmpty())
    }
    TopLevelContent.Items(
      nothingPicked,
      create = TitleCreate(actions.onCreate, label = Res.string.add, description = Res.string.create_preset),
      onNewFolder = actions.onNewFolder.takeIf { !list.active },
      reorder = reorder,
      keyHints = keyHints,
      scroll = list.listState,
    ) {
      PresetRows(state, actions, shown, focus, list)
    }
  }
  TopLevelScreen(Destination.Library, content, modifier, kindPicker)
}

private val StoredPresets = StoredRows(
  RowIdentity(PresetSummary::id, PresetSummary::name),
  PresetDeletion,
) { preset, work, onConfirm, onDismiss -> PresetDeleteQuestion(work, preset.name, onConfirm, onDismiss) }


private fun LazyListScope.importRows(
  imports: PresetImportState,
  otherImportRunning: Boolean,
  actions: PresetsActions,
  density: ListDensity,
) {
  items(imports.failures, key = { "failure-${it.importId}" }) { failure ->
    FailureNote(failure, otherImportRunning, actions, listMotion())
  }
  items(listOfNotNull(imports.running) + imports.waiting, key = { "import-${it.id}" }) { queued ->
    val line = if (queued == imports.running) {
      RowLine.Running(stringResource(Res.string.import_importing))
    } else {
      RowLine.Plain(stringResource(Res.string.import_waiting))
    }
    ListRow(
      queued.fileName,
      line,
      onClick = null,
      modifier = listMotion(),
      density = density,
      avatar = { RowTile(Res.drawable.ic_draft, density) },
    )
  }
}

@Composable
private fun PresetRows(
  state: PresetsState,
  actions: PresetsActions,
  shown: RowsShown,
  focus: DeleteFocus,
  list: ReorderableList,
) {
  val inPane = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val density = if (inPane) ListDensity.Pane else ListDensity.Screen
  val focusModifier = rememberFocusAfterDelete(state.listing, StoredPresets.identity, focus, list)
  val presets = state.listing.loaded.orEmpty()
  val listModifier = Modifier.fillMaxSize().onKeyEvent { event ->
    val goUp = event.type == KeyEventType.KeyDown && event.key == Key.Backspace &&
      state.openFolder != null && !list.active
    goUp.also { if (it) actions.onGoUpFolder() }
  }
  ReorderableColumn(list, presets, StoredPresets.identity, topLevelListPadding(inPane), listModifier) {
    item(key = "folder-bar") {
      FolderBar(
        rootLabel = stringResource(Res.string.folder_all_presets),
        path = state.folderPath,
        density = density,
        onSelectFolder = actions.onOpenFolder,
        onRenameFolder = actions.onRenameFolder,
        onMoveFolder = actions.onMoveFolder,
        onDeleteFolder = actions.onDeleteFolder,
        modifier = Modifier.padding(horizontal = drawnBoxInset(density)),
      )
    }
    state.deleteFailedFolder?.let { failed ->
      item(key = "folder-delete-failed") {
        RetryNote(
          headline = stringResource(Res.string.folder_delete_failed_headline, failed.name),
          detail = Res.string.folder_delete_failed_detail,
          modifier = Modifier.padding(horizontal = drawnBoxInset(density)),
          onRetry = { actions.onRetryDeleteFolder(failed) },
        )
      }
    }
    importRows(state.imports, state.otherImportRunning, actions, density)
    when (val listing = state.listing) {
      Listing.Loading -> item(key = "loading") { Skeleton { RowSkeletons() } }
      Listing.CouldNotLoad -> item(key = "error") {
        RetryNote(
          stringResource(Res.string.presets_error),
          Res.string.presets_error_detail,
          modifier = Modifier.padding(horizontal = drawnBoxInset(density)),
          onRetry = actions.onRetry,
        )
      }
      is Listing.Loaded -> loadedPresetRows(state, listing, presets, shown, density, actions, focusModifier)
    }
  }
}

private fun ReorderableListScope<PresetSummary>.loadedPresetRows(
  state: PresetsState,
  listing: Listing.Loaded<PresetSummary>,
  presets: List<PresetSummary>,
  shown: RowsShown,
  density: ListDensity,
  actions: PresetsActions,
  focusModifier: (String) -> Modifier,
) {
  val markedDefaultId = listing.items.markedDefaultId(listing.defaultId, PresetSummary::id, PresetSummary::name)
  rowWorkNotes(listing.rowsAtWork(StoredPresets, shown.pageInDetail), StoredPresets, actions.onRow)
  if (!reordering) {
    items(state.folders, key = { "folder-${it.folder.id}" }) { folderRow ->
      FolderListRow(
        item = folderRow,
        kind = LibraryItemKind.Preset,
        density = density,
        onOpen = actions.onOpenFolder,
        onRename = actions.onRenameFolder,
        onMove = actions.onMoveFolder,
        onDelete = actions.onDeleteFolder,
        modifier = listMotion(),
      )
    }
  }
  reorderableRows { preset, row ->
    PresetRow(
      preset,
      RowState(preset.id == listing.defaultId, preset.id == markedDefaultId, preset.id == shown.selected),
      density,
      row,
      actions,
      row.modifier.then(focusModifier(preset.id.toString())),
    )
  }
  val openFolder = state.openFolder
  val idleImports = state.imports.running == null && state.imports.waiting.isEmpty()
  val folderEmpty = openFolder != null && state.folders.isEmpty() && presets.isEmpty()
  if (folderEmpty && idleImports) {
    item(key = "folder-empty") {
      Text(
        text = stringResource(Res.string.folder_empty_presets, openFolder.name),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = drawnBoxInset(density), vertical = GlorianaTheme.spacing.s24),
        style = GlorianaTheme.type.material.bodyMedium,
        color = GlorianaTheme.colors.textMuted,
        textAlign = TextAlign.Center,
      )
    }
  }
  val hasContent = presets.isNotEmpty() || state.folders.isNotEmpty() || openFolder != null
  if (hasContent && !reordering) {
    item(key = ADD_ROW_KEY) {
      Column(
        listMotion()
          .padding(top = GlorianaTheme.spacing.s8)
          .padding(horizontal = drawnBoxInset(density)),
      ) {
        val size = AddRowSize.forDensity(density)
        AddRow(stringResource(Res.string.create_preset), actions.onCreate, size, focusModifier(ADD_ROW_KEY))
      }
    }
  }
}

@Composable
private fun PresetRow(
  preset: PresetSummary,
  state: RowState,
  density: ListDensity,
  row: ReorderRow,
  actions: PresetsActions,
  modifier: Modifier = Modifier,
) {
  ListRow(
    name = preset.name,
    line = RowLine.Plain(entriesLine(preset.entries, preset.entriesOn)),
    onClick = row.onClick { actions.onOpen(preset.id) },
    modifier = modifier,
    selection = state.selection,
    density = density,
    nameMark = { DefaultMark(state.showDefaultMark) },
    trailing = row.trailing { PresetRowMenu(preset, state, actions) },
    avatar = row.avatar { RowTile(Res.drawable.ic_view_list, density) },
    shared = SharedItem.preset(preset.id),
  )
}

@Composable
private fun PresetRowMenu(preset: PresetSummary, state: RowState, actions: PresetsActions) {
  val items = listOfNotNull(
    makeDefaultMenuItem(state.isDefault) { actions.onRow(RowAction.MakeDefault(preset.id, preset.name)) },
    MenuItem(
      stringResource(Res.string.folder_move_to),
      Res.drawable.ic_drive_file_move,
      onClick = { actions.onMovePreset(preset) },
    ),
    deleteMenuItem(PresetDeletion, state.isDefault) { actions.onRow(RowAction.AskToDelete(preset.id)) },
  )
  GlorianaMoreMenu(stringResource(Res.string.more_for, preset.name), items)
}

@Composable
fun entriesLine(entries: Int, on: Int): String =
  pluralStringResource(Res.plurals.preset_entries_on, entries, entries, on)

@Composable
private fun FailureNote(
  failure: ImportFailureNote,
  otherImportRunning: Boolean,
  actions: PresetsActions,
  modifier: Modifier = Modifier,
) {
  val dismiss = { actions.onDismissFailure(failure) }
  NoteCard(modifier.padding(bottom = GlorianaTheme.spacing.s8), onDismiss = dismiss) {
    NoteLine(failure.text())
    GatedImportButton(
      stringResource(Res.string.choose_another_file),
      actions.onImport,
      disabled = otherImportRunning,
      icon = Res.drawable.ic_file_open,
    )
  }
}

private class FailureText(val bold: StringResource, val plain: StringResource?)

private val PresetImportFailure.text: FailureText
  get() = when (this) {
    PresetImportFailure.CantBeOpened ->
      FailureText(Res.string.reason_cant_open, Res.string.reason_cant_open_detail)
    PresetImportFailure.Damaged -> FailureText(Res.string.reason_damaged_json, null)
    PresetImportFailure.NotAPreset ->
      FailureText(Res.string.preset_import_not_a_preset, Res.string.preset_import_not_a_preset_detail)
    PresetImportFailure.TooLarge -> FailureText(Res.string.preset_import_too_large, null)
    PresetImportFailure.StorageFull ->
      FailureText(Res.string.reason_storage_full, Res.string.reason_storage_full_detail)
    PresetImportFailure.CouldNotSave ->
      FailureText(Res.string.reason_not_saved, Res.string.reason_not_saved_detail)
  }

@Composable
private fun ImportFailureNote.text(): AnnotatedString {
  val text = reason.text
  return boldThenPlain(stringResource(text.bold, fileName), text.plain?.let { stringResource(it) })
}
