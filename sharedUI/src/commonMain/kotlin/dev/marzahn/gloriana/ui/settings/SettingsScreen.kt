package dev.marzahn.gloriana.ui.settings

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.AddRowSize
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.EmptyState
import dev.marzahn.gloriana.ui.components.GlorianaSwitch
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.aboveOthersWhileFocused
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.components.rowInset
import dev.marzahn.gloriana.ui.bulkimport.BulkImportOrigin
import dev.marzahn.gloriana.ui.bulkimport.BulkImportRoute
import dev.marzahn.gloriana.ui.bulkimport.openBulkImport
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.CreateConnectionSheet
import dev.marzahn.gloriana.ui.connections.DeleteConnectionQuestion
import dev.marzahn.gloriana.ui.connections.ModelSettingsRoute
import dev.marzahn.gloriana.ui.connections.PassphraseRoute
import dev.marzahn.gloriana.ui.connections.hostOf
import dev.marzahn.gloriana.ui.connections.label
import dev.marzahn.gloriana.ui.connections.secretsLine
import dev.marzahn.gloriana.ui.files.FilePickerFactory
import dev.marzahn.gloriana.ui.files.FolderPickerFactory
import dev.marzahn.gloriana.ui.lists.ReorderRow
import dev.marzahn.gloriana.ui.lists.ReorderableColumn
import dev.marzahn.gloriana.ui.lists.ReorderableList
import dev.marzahn.gloriana.ui.lists.RowAtWork
import dev.marzahn.gloriana.ui.lists.RowIdentity
import dev.marzahn.gloriana.ui.lists.RowSkeletons
import dev.marzahn.gloriana.ui.lists.RowState
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.lists.StoredRowMenu
import dev.marzahn.gloriana.ui.lists.StoredRows
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.lists.rememberReorderableList
import dev.marzahn.gloriana.ui.lists.rememberRowFocus
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.lists.topLevelListPadding
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.TitleControls
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.navigation.detailPage
import dev.marzahn.gloriana.ui.navigation.pushedPages
import dev.marzahn.gloriana.ui.navigation.replaceTop
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.connections_empty
import dev.marzahn.gloriana.ui.resources.connections_empty_text
import dev.marzahn.gloriana.ui.resources.connections_error
import dev.marzahn.gloriana.ui.resources.connections_error_detail
import dev.marzahn.gloriana.ui.resources.create_connection
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_auto_fix_high_20
import dev.marzahn.gloriana.ui.resources.ic_hub
import dev.marzahn.gloriana.ui.resources.ic_hub_20
import dev.marzahn.gloriana.ui.resources.ic_image_20
import dev.marzahn.gloriana.ui.resources.ic_password_20
import dev.marzahn.gloriana.ui.resources.ic_settings
import dev.marzahn.gloriana.ui.resources.ic_summarize_20
import dev.marzahn.gloriana.ui.resources.ic_tune_20
import dev.marzahn.gloriana.ui.resources.joined_by_dot
import dev.marzahn.gloriana.ui.resources.load_images
import dev.marzahn.gloriana.ui.resources.load_images_row
import dev.marzahn.gloriana.ui.resources.load_images_row_short
import dev.marzahn.gloriana.ui.resources.model_settings
import dev.marzahn.gloriana.ui.resources.model_settings_row
import dev.marzahn.gloriana.ui.resources.model_settings_row_short
import dev.marzahn.gloriana.ui.resources.passphrase
import dev.marzahn.gloriana.ui.resources.passphrase_row
import dev.marzahn.gloriana.ui.resources.passphrase_row_short
import dev.marzahn.gloriana.ui.resources.settings_group_connections
import dev.marzahn.gloriana.ui.resources.settings_nothing_picked
import dev.marzahn.gloriana.ui.resources.settings_nothing_picked_text
import dev.marzahn.gloriana.ui.resources.summary_settings
import dev.marzahn.gloriana.ui.resources.summary_settings_row
import dev.marzahn.gloriana.ui.resources.summary_settings_row_short
import dev.marzahn.gloriana.ui.resources.writing_settings
import dev.marzahn.gloriana.ui.resources.writing_settings_row
import dev.marzahn.gloriana.ui.resources.writing_settings_row_short
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonsRoute
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsRoute
import dev.marzahn.gloriana.ui.settings.tavo.TavoBackupFileChoice
import dev.marzahn.gloriana.ui.settings.tavo.TavoImportRoute
import dev.marzahn.gloriana.ui.settings.writing.WritingSettingsRoute
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

internal val StoredConnections = StoredRows(
  RowIdentity<ConnectionRowState>(ConnectionRowState::id) { it.connection.fields.name },
  DefaultDeletion.Allowed,
) { row, work, onConfirm, onDismiss ->
  DeleteConnectionQuestion(row.connection, row.isDefault, row.summaries, work, onConfirm, onDismiss)
}

class SettingsActions(
  val onOpen: (NavKey) -> Unit,
  val onCreate: () -> Unit,
  val onIntent: (SettingsIntent) -> Unit,
  val onPickTavoBackup: () -> Unit,
  val onPickSillyTavern: () -> Unit,
)

internal fun SettingsState.rowsAtWork(pageInDetail: Uuid?): List<RowAtWork<ConnectionRowState>> =
  (connections as? ConnectionsList.Loaded)?.rows?.let { StoredConnections.atWork(it, rowWork, pageInDetail) }.orEmpty()

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
  val viewModel: SettingsViewModel = koinViewModel()
  val state by viewModel.state.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val ids: IdFactory = koinInject()
  val pickerFactory: FilePickerFactory = koinInject()
  val folderPickerFactory: FolderPickerFactory = koinInject()
  var creating by rememberSaveable { mutableStateOf(false) }
  val sillyTavernPicker = folderPickerFactory.rememberPicker { folder ->
    if (viewModel.startSillyTavernImport(folder)) {
      navigator.openBulkImport(BulkImportOrigin.Settings)
    }
  }
  val tavoPicker = pickerFactory.rememberPicker(TavoBackupFileChoice) { files ->
    files.firstOrNull()?.let { file ->
      viewModel.on(SettingsIntent.StartTavoImport(file))
      navigator.replaceTop(Destination.Settings, TavoImportRoute)
    }
  }
  DisposableEffect(viewModel) {
    viewModel.onSettingsShown(true)
    onDispose { viewModel.onSettingsShown(false) }
  }
  val actions = SettingsActions(
    onOpen = { navigator.replaceTop(Destination.Settings, it) },
    onCreate = { creating = true },
    onIntent = viewModel::on,
    onPickTavoBackup = tavoPicker::pick,
    onPickSillyTavern = sillyTavernPicker::pick,
  )
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val selected = navigator.pushedPages(Destination.Settings).firstOrNull()?.takeIf { onWorkbench }
  val rows = RowsShown(
    (selected as? ConnectionRoute.Saved)?.id,
    (navigator.detailPage(Destination.Settings) as? ConnectionRoute.Saved)?.id,
  ).onlyOnWorkbench(onWorkbench)
  SettingsContent(state, actions, selected, rows, viewModel.moves, modifier)
  if (creating) {
    CreateConnectionSheet(
      onPick = { start ->
        creating = false
        navigator.replaceTop(Destination.Settings, ConnectionRoute.New(start, Opening.fresh(ids)))
      },
      onDismiss = { creating = false },
    )
  }
  SettingsSheets(state, rows.pageInDetail, viewModel::on)
}

@Composable
internal fun SettingsContent(
  state: SettingsState,
  actions: SettingsActions,
  selected: NavKey?,
  rows: RowsShown,
  moves: UserOrderMoves<*>,
  modifier: Modifier = Modifier,
) {
  val connections = (state.connections as? ConnectionsList.Loaded)?.rows
  val empty = connections?.isEmpty() == true
  val nothingPicked = if (empty) {
    connectionsEmptyBlock(actions.onCreate)
  } else {
    EmptyBlock(
      Res.drawable.ic_settings,
      stringResource(Res.string.settings_nothing_picked),
      stringResource(Res.string.settings_nothing_picked_text),
    )
  }
  val list = rememberReorderableList(moves, keyOf = Uuid::toString)
  val reorder = list.control(stringResource(Res.string.settings_group_connections), connections.orEmpty().size)
  val content = TopLevelContent.Items(
    nothingPicked,
    TitleControls(reorder = reorder),
    keyHints = list.keyHints(hasItems = !list.active || connections.orEmpty().isNotEmpty()),
    scroll = list.listState,
  ) {
    SettingsList(state, actions, selected, rows, list)
  }
  TopLevelScreen(Destination.Settings, content, modifier)
}

@Composable
private fun connectionsEmptyBlock(onCreate: () -> Unit) = EmptyBlock(
  Res.drawable.ic_hub,
  stringResource(Res.string.connections_empty),
  stringResource(Res.string.connections_empty_text),
  EmptyAction(stringResource(Res.string.create_connection), Res.drawable.ic_add_20, onCreate, enabled = true),
)

private class ListScope(
  val state: SettingsState,
  val actions: SettingsActions,
  val selected: NavKey?,
  val rows: RowsShown,
  val density: ListDensity,
  val focus: (String) -> Modifier,
)

@Composable
private fun SettingsList(
  state: SettingsState,
  actions: SettingsActions,
  selected: NavKey?,
  shown: RowsShown,
  list: ReorderableList,
) {
  val inPane = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val spacing = GlorianaTheme.spacing
  val rows = SettingsRows(state, inPane, list.active)
  val focus = rememberRowFocus(list, rows.focusAfterDelete) { actions.onIntent(SettingsIntent.Focused) }
  val density = if (inPane) ListDensity.Pane else ListDensity.Screen
  val scope = ListScope(state, actions, selected, shown, density, focus)
  ReorderableColumn(
    list,
    rows.connections,
    StoredConnections.identity,
    if (inPane) topLevelListPadding(top = spacing.s8) else topLevelListPadding(),
    Modifier.fillMaxSize(),
  ) {
    items(rows.before, key = { it.key }) { item -> MovingItem(scope, item) }
    reorderableRows { connection, row ->
      ConnectionRow(
        connection,
        RowState(connection.isDefault, connection.showDefaultMark, connection.id == shown.selected),
        density,
        actions,
        row,
        { actions.onOpen(ConnectionRoute.Saved(connection.id)) },
        row.modifier.then(focus(connection.id.toString())),
      )
    }
    items(rows.after, key = { it.key }) { item -> MovingItem(scope, item) }
  }
}

@Composable
private fun LazyItemScope.MovingItem(scope: ListScope, item: SettingsItem) =
  Box(Modifier.listMotion(this).aboveOthersWhileFocused()) { Item(scope, item) }

@Composable
private fun Item(scope: ListScope, item: SettingsItem) = with(scope) {
  val spacing = GlorianaTheme.spacing
  when (item) {
    is SettingsItem.Group -> GroupLabel(stringResource(item.title), density.rowInset)
    SettingsItem.Notes -> ConnectionNotes(state, rows.pageInDetail, actions.onIntent)
    SettingsItem.Loading -> Skeleton { RowSkeletons() }
    SettingsItem.LoadFailed -> RetryNote(
      stringResource(Res.string.connections_error),
      Res.string.connections_error_detail,
    ) { actions.onIntent(SettingsIntent.Retry) }
    SettingsItem.Add -> AddRow(
      stringResource(Res.string.create_connection),
      actions.onCreate,
      AddRowSize.forDensity(density),
      Modifier.padding(top = spacing.s8)
        .padding(horizontal = drawnBoxInset(density))
        .then(focus(item.key)),
    )
    SettingsItem.Empty -> EmptyState(
      connectionsEmptyBlock(actions.onCreate),
      Modifier.fillMaxWidth().padding(vertical = spacing.s24),
      actionModifier = focus(item.key),
    )
    is SettingsItem.Row -> SettingRowItem(item)
  }
}

@Composable
private fun ListScope.SettingRowItem(item: SettingsItem.Row) {
  val preferences = state.preferences
  when (item) {
    SettingsItem.Row.ModelSettings -> RouteDestinationRow(
      ModelSettingsRoute, Res.string.model_settings,
      ExplanationCopy(Res.string.model_settings_row, Res.string.model_settings_row_short), Res.drawable.ic_tune_20,
    )
    SettingsItem.Row.Passphrase -> RouteDestinationRow(
      PassphraseRoute, Res.string.passphrase,
      ExplanationCopy(Res.string.passphrase_row, Res.string.passphrase_row_short), Res.drawable.ic_password_20,
    )
    SettingsItem.Row.AppearanceRow -> AppearanceRow(
      preferences.appearance.current, density,
      onOpen = { actions.onIntent(PreferenceIntent.AppearanceSheet(ChoiceSheetIntent.Open)) },
    )
    SettingsItem.Row.LoadImages -> LoadImagesRow(preferences.loadsImages, density) {
      actions.onIntent(PreferenceIntent.LoadImages(it))
    }
    SettingsItem.Row.JavaScriptLevel -> JavaScriptLevelRow(
      preferences.javaScriptLevel.current, density,
      onOpen = { actions.onIntent(PreferenceIntent.JavaScriptSheet(ChoiceSheetIntent.Open)) },
    )
    SettingsItem.Row.ShortcutButtons ->
      ShortcutButtonsRow(preferences.shortcutButtons, selected == ShortcutButtonsRoute, density) {
        actions.onOpen(ShortcutButtonsRoute)
      }
    SettingsItem.Row.SummarySettings -> RouteDestinationRow(
      SummarySettingsRoute(), Res.string.summary_settings,
      ExplanationCopy(Res.string.summary_settings_row, Res.string.summary_settings_row_short),
      Res.drawable.ic_summarize_20,
    )
    SettingsItem.Row.WritingSettings -> RouteDestinationRow(
      WritingSettingsRoute, Res.string.writing_settings,
      ExplanationCopy(Res.string.writing_settings_row, Res.string.writing_settings_row_short),
      Res.drawable.ic_auto_fix_high_20,
    )
    SettingsItem.Row.StartTabRow -> StartTabRow(
      preferences.startTab.current, density,
      onOpen = { actions.onIntent(PreferenceIntent.StartTabSheet(ChoiceSheetIntent.Open)) },
    )
    SettingsItem.Row.SillyTavernImport -> SillyTavernImportRow(
      status = state.imports.sillyTavern,
      selected = selected == BulkImportRoute(BulkImportOrigin.Settings),
      density = density,
      onPick = actions.onPickSillyTavern,
      onOpen = { actions.onOpen(BulkImportRoute(BulkImportOrigin.Settings)) },
    )
    SettingsItem.Row.TavoImport -> TavoImportRow(
      status = state.imports.tavo,
      selected = selected == TavoImportRoute,
      density = density,
      onPick = actions.onPickTavoBackup,
      onOpen = { actions.onOpen(TavoImportRoute) },
    )
  }
}

@Composable
private fun ListScope.RouteDestinationRow(
  route: NavKey,
  title: StringResource,
  explanation: ExplanationCopy,
  icon: DrawableResource,
) {
  DestinationRow(
    stringResource(title),
    explanation.line(density),
    icon,
    selected == route,
    density,
  ) { actions.onOpen(route) }
}

@Composable
private fun LoadImagesRow(loads: Boolean, density: ListDensity, onChange: (Boolean) -> Unit) {
  val source = remember { MutableInteractionSource() }
  val indication = GlorianaIndication(GlorianaTheme.shapes.control)
  ListRow(
    name = stringResource(Res.string.load_images),
    line = ExplanationCopy(Res.string.load_images_row, Res.string.load_images_row_short).line(density),
    onClick = null,
    modifier = Modifier.toggleable(loads, source, indication, role = Role.Switch, onValueChange = onChange),
    density = density,
    trailing = { GlorianaSwitch(loads, onCheckedChange = null, interactionSource = source, drawsStates = false) },
    avatar = { RowTile(Res.drawable.ic_image_20, density) },
  )
}

@Composable
private fun ConnectionRow(
  connection: ConnectionRowState,
  state: RowState,
  density: ListDensity,
  actions: SettingsActions,
  row: ReorderRow,
  onOpen: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val fields = connection.connection.fields
  val line = secretsLine(connection.secrets, short = density == ListDensity.Pane)
    ?: RowLine.Plain(stringResource(Res.string.joined_by_dot, fields.model, hostOf(fields.baseUrl)))
  ListRow(
    name = fields.name,
    line = line,
    onClick = row.onClick(onOpen),
    modifier = modifier,
    selection = state.selection,
    density = density,
    nameMark = { DefaultMark(state.showDefaultMark) },
    thirdLine = RowLine.Plain(stringResource(fields.format.label)),
    trailing = row.trailing {
      StoredRowMenu(connection, state, StoredConnections) { actions.onIntent(SettingsIntent.Row(it)) }
    },
    avatar = row.avatar { RowTile(Res.drawable.ic_hub_20, density) },
    shared = SharedItem.connection(connection.id),
  )
}

