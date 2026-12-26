package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.regexscripts.storage.ListedRegexSet
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.AddRowSize
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowSelection
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.files.RowExportActions
import dev.marzahn.gloriana.ui.files.rememberFilePicker
import dev.marzahn.gloriana.ui.files.rememberFileSaver
import dev.marzahn.gloriana.ui.lists.ADD_ROW_KEY
import dev.marzahn.gloriana.ui.lists.DeleteFocus
import dev.marzahn.gloriana.ui.lists.KeyHints
import dev.marzahn.gloriana.ui.lists.KeyedColumn
import dev.marzahn.gloriana.ui.lists.KeyedList
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.lists.RowDeleteQuestions
import dev.marzahn.gloriana.ui.lists.RowIdentity
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.lists.StoredRows
import dev.marzahn.gloriana.ui.lists.couldNotLoadNote
import dev.marzahn.gloriana.ui.lists.deleteMenuItem
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.lists.loaded
import dev.marzahn.gloriana.ui.lists.loadingRows
import dev.marzahn.gloriana.ui.lists.rememberFocusAfterDelete
import dev.marzahn.gloriana.ui.lists.rememberKeyedList
import dev.marzahn.gloriana.ui.lists.rowDeleteNotes
import dev.marzahn.gloriana.ui.lists.rowsAtWork
import dev.marzahn.gloriana.ui.lists.topLevelListPadding
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.OpenPagesWhileShown
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.TitleControls
import dev.marzahn.gloriana.ui.navigation.TitleCreate
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.create_regex_set
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_find_replace
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.regex_importing_file
import dev.marzahn.gloriana.ui.resources.regex_sets_empty
import dev.marzahn.gloriana.ui.resources.regex_sets_empty_text
import dev.marzahn.gloriana.ui.resources.regex_sets_error
import dev.marzahn.gloriana.ui.resources.regex_sets_error_detail
import dev.marzahn.gloriana.ui.resources.regex_sets_nothing_picked
import dev.marzahn.gloriana.ui.resources.regex_sets_nothing_picked_text
import dev.marzahn.gloriana.ui.state.rememberSavedUuid
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

internal val RegexZipFileChoice = FileChoice.byExtension(listOf("zip"), several = false)

private val StoredRegexSetRows = StoredRows(
  RowIdentity<ListedRegexSet>({ it.set.id }) { it.set.name },
  DefaultDeletion.Allowed,
) { listed, work, onConfirm, onDismiss ->
  RegexSetDeleteQuestion(work, listed.set.name, listed.set.scripts.size, listed.chatCount, onConfirm, onDismiss)
}

class RegexSetsActions(
  val onCreate: () -> Unit = {},
  val onOpen: (Uuid) -> Unit = {},
  val onRetry: () -> Unit = {},
  val onRow: (RowAction.Delete) -> Unit = {},
  val export: RowExportActions<ListedRegexSet> = RowExportActions(),
  val onDismissImportFailure: () -> Unit = {},
)

@Composable
fun RegexSetsLibrary(
  kindPicker: @Composable (edgePadding: Dp) -> Unit,
  listState: LazyListState,
  modifier: Modifier = Modifier,
) {
  val viewModel: RegexSetsViewModel = koinViewModel()
  val listing by viewModel.listing.collectAsStateWithLifecycle()
  val importState by viewModel.importState.collectAsStateWithLifecycle()
  val otherImportRunning by viewModel.otherImportRunning.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val ids: IdFactory = koinInject()
  val exports by viewModel.exportStates.collectAsStateWithLifecycle()
  var exporting by rememberSavedUuid()
  var creating by rememberSaveable { mutableStateOf(false) }
  val saver = rememberFileSaver { target -> exporting?.let { id -> viewModel.export(id, target) } }
  val zipPicker = rememberFilePicker(RegexZipFileChoice) { files -> files.firstOrNull()?.let(viewModel::importZip) }
  OpenPagesWhileShown(Destination.Library, viewModel::openPagesWhileShown) { navigator.pickRegexSet(it) }
  val actions = RegexSetsActions(
    onCreate = { creating = true },
    onOpen = navigator::pickRegexSet,
    onRetry = viewModel::retry,
    onRow = viewModel::on,
    export = RowExportActions(
      onExport = { listed ->
        exporting = listed.set.id
        saver.chooseZipFor(listed.set.name)
      },
      onDismiss = viewModel::dismissExport,
    ),
    onDismissImportFailure = viewModel::dismissImportFailure,
  )
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val deleted by viewModel.lastDeleted.collectAsStateWithLifecycle()
  val focus = DeleteFocus(deleted, viewModel::focused)
  val shown = RowsShown(navigator.shownRegexSet(), navigator.regexSetPageInDetail()).onlyOnWorkbench(onWorkbench)
  RegexSetsContent(listing, importState, actions, shown, kindPicker, modifier, focus, exports, listState)
  RowDeleteQuestions(listing.rowsAtWork(StoredRegexSetRows, shown.pageInDetail), StoredRegexSetRows, actions.onRow)
  if (creating) {
    CreateRegexSetSheet(
      onStartEmpty = { creating = false; navigator.createRegexSet(ids) },
      onImportZip = { creating = false; zipPicker.pick() },
      onDismiss = { creating = false },
      importDisabled = otherImportRunning || importState.isRunning,
    )
  }
}

@Composable
internal fun RegexSetsContent(
  listing: Listing<ListedRegexSet>,
  importState: RegexSetImportState,
  actions: RegexSetsActions,
  shown: RowsShown,
  kindPicker: @Composable (edgePadding: Dp) -> Unit,
  modifier: Modifier = Modifier,
  focus: DeleteFocus = DeleteFocus(null) {},
  exports: Map<Uuid, ExportState> = emptyMap(),
  listState: LazyListState = rememberLazyListState(),
) {
  val emptyList = listing.loaded?.isEmpty() == true && !importState.isRunning && importState.failure == null
  val content = if (emptyList) {
    TopLevelContent.Empty(
      EmptyBlock(
        icon = Res.drawable.ic_find_replace,
        heading = stringResource(Res.string.regex_sets_empty),
        text = stringResource(Res.string.regex_sets_empty_text),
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
      icon = Res.drawable.ic_find_replace,
      heading = stringResource(Res.string.regex_sets_nothing_picked),
      text = stringResource(Res.string.regex_sets_nothing_picked_text),
    )
    val list = rememberKeyedList(listState)
    TopLevelContent.Items(
      nothingPicked,
      TitleControls(
        create = TitleCreate(actions.onCreate, label = Res.string.add, description = Res.string.create_regex_set),
      ),
      keyHints = KeyHints.Browse.takeIf { listing is Listing.Loaded && listing.items.isNotEmpty() },
      scroll = list.listState,
    ) {
      RegexSetRows(listing, importState, actions, shown, focus, exports, list)
    }
  }
  TopLevelScreen(Destination.Library, content, modifier, kindPicker)
}

@Composable
private fun RegexSetRows(
  listing: Listing<ListedRegexSet>,
  importState: RegexSetImportState,
  actions: RegexSetsActions,
  shown: RowsShown,
  focus: DeleteFocus,
  exports: Map<Uuid, ExportState>,
  list: KeyedList,
) {
  val inPane = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val density = if (inPane) ListDensity.Pane else ListDensity.Screen
  val atWork = listing.rowsAtWork(StoredRegexSetRows, shown.pageInDetail)
  val rows = listing.loaded.orEmpty().map { listed -> ExportableRegexSet(listed, exports[listed.set.id]) }
  val focusModifier = rememberFocusAfterDelete(listing, StoredRegexSetRows.identity, focus, list)
  KeyedColumn(list, topLevelListPadding(), Modifier.fillMaxSize()) {
    importStatusItems(importState, density, actions.onDismissImportFailure)
    when (listing) {
      Listing.Loading -> loadingRows()
      Listing.CouldNotLoad ->
        couldNotLoadNote(Res.string.regex_sets_error, Res.string.regex_sets_error_detail, density, actions.onRetry)
      is Listing.Loaded -> {
        rowDeleteNotes(atWork, StoredRegexSetRows, actions.onRow)
        loadedRegexSetItems(rows, shown.selected, density, actions, focusModifier)
      }
    }
  }
}

private class ExportableRegexSet(val listed: ListedRegexSet, val export: ExportState?)

private fun LazyListScope.importStatusItems(
  importState: RegexSetImportState,
  density: ListDensity,
  onDismissFailure: () -> Unit,
) {
  importState.runningFileName?.let { fileName ->
    item(key = "importing") {
      RunningLine(
        stringResource(Res.string.regex_importing_file, fileName),
        Modifier.padding(horizontal = drawnBoxInset(density)).padding(bottom = GlorianaTheme.spacing.s8),
      )
    }
  }
  importState.failure?.let { failure ->
    item(key = "import-failure-${failure.id}") {
      RegexImportFailureCard(
        failure,
        onDismiss = onDismissFailure,
        modifier = Modifier.padding(horizontal = drawnBoxInset(density)).padding(bottom = GlorianaTheme.spacing.s8),
      )
    }
  }
}

private fun LazyListScope.loadedRegexSetItems(
  rows: List<ExportableRegexSet>,
  selected: Uuid?,
  density: ListDensity,
  actions: RegexSetsActions,
  focusModifier: (String) -> Modifier,
) {
  rows.forEach { row ->
    val export = row.export ?: return@forEach
    val set = row.listed.set
    item(key = "export-${set.id}") {
      RegexSetExportNote(
        export,
        onExportAgain = { actions.export.onExport(row.listed) },
        onDismiss = { actions.export.onDismiss(set.id) },
        modifier = Modifier
          .listMotion(this)
          .padding(horizontal = drawnBoxInset(density))
          .padding(bottom = GlorianaTheme.spacing.s8),
      )
    }
  }
  items(rows, key = { it.listed.set.id.toString() }) { row ->
    val listed = row.listed
    RegexSetRow(
      listed,
      selected = listed.set.id == selected,
      density = density,
      actions = actions,
      export = row.export,
      modifier = Modifier.listMotion(this).then(focusModifier(listed.set.id.toString())),
    )
  }
  item(key = ADD_ROW_KEY) {
    AddRow(
      stringResource(Res.string.create_regex_set),
      actions.onCreate,
      AddRowSize.forDensity(density),
      Modifier.listMotion(this)
        .padding(top = GlorianaTheme.spacing.s8)
        .padding(horizontal = drawnBoxInset(density))
        .then(focusModifier(ADD_ROW_KEY)),
    )
  }
}

@Composable
private fun RegexSetRow(
  listed: ListedRegexSet,
  selected: Boolean,
  density: ListDensity,
  actions: RegexSetsActions,
  export: ExportState?,
  modifier: Modifier = Modifier,
) {
  val set = listed.set
  ListRow(
    name = set.name,
    line = RowLine.Plain(regexSetListedLine(set.scripts.size, listed.chatCount)),
    onClick = { actions.onOpen(set.id) },
    modifier = modifier,
    selection = if (selected) RowSelection.Selected else RowSelection.Unselected,
    density = density,
    trailing = {
      GlorianaMoreMenu(
        stringResource(Res.string.more_for, set.name),
        listOf(
          regexExportMenuItem(export, hasChanges = false) { actions.export.onExport(listed) },
          deleteMenuItem(DefaultDeletion.Allowed, isDefault = false) {
            actions.onRow(StoredRegexSetRows.askToDelete(listed))
          },
        ),
      )
    },
    avatar = { RowTile(Res.drawable.ic_find_replace, density) },
    shared = SharedItem.regexSet(set.id),
  )
}
