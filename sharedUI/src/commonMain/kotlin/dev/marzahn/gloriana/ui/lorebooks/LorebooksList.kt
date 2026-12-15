package dev.marzahn.gloriana.ui.lorebooks

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.lorebook.ListedLorebook
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.Mark
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowSelection
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.rememberFileSaver
import dev.marzahn.gloriana.ui.lists.ADD_ROW_KEY
import dev.marzahn.gloriana.ui.lists.DeleteFocus
import dev.marzahn.gloriana.ui.lists.KeyHints
import dev.marzahn.gloriana.ui.lists.KeyedColumn
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.lists.RowDeleteQuestions
import dev.marzahn.gloriana.ui.lists.RowIdentity
import dev.marzahn.gloriana.ui.lists.RowSkeletons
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
import dev.marzahn.gloriana.ui.navigation.TitleCreate
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_lorebook
import dev.marzahn.gloriana.ui.resources.everywhere_mark
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.resources.lorebooks_empty
import dev.marzahn.gloriana.ui.resources.lorebooks_empty_text
import dev.marzahn.gloriana.ui.resources.lorebooks_error
import dev.marzahn.gloriana.ui.resources.lorebooks_error_detail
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
fun LorebooksLibrary(kindPicker: @Composable (edgePadding: Dp) -> Unit, modifier: Modifier = Modifier) {
  val viewModel: LorebooksViewModel = koinViewModel()
  val listing by viewModel.listing.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val ids: IdFactory = koinInject()
  val exports by viewModel.exportStates.collectAsStateWithLifecycle()
  var exporting by rememberSavedUuid()
  val saver = rememberFileSaver { target -> exporting?.let { id -> viewModel.export(id, target) } }
  val actions = LorebooksActions(
    onCreate = { navigator.createLorebook(ids) },
    onOpen = navigator::pickLorebook,
    onRetry = viewModel::retry,
    onRow = viewModel::on,
    onExport = { listed ->
      exporting = listed.item.id
      saver.chooseFor(listed.item.name)
    },
    onDismissExport = viewModel::dismissExport,
  )
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val deleted by viewModel.lastDeleted.collectAsStateWithLifecycle()
  val focus = DeleteFocus(deleted, viewModel::focused)
  val shown = RowsShown(navigator.shownLorebook(), navigator.lorebookPageInDetail()).onlyOnWorkbench(onWorkbench)
  LorebooksContent(listing, actions, shown, kindPicker, modifier, focus, exports)
  RowDeleteQuestions(listing.rowsAtWork(StoredLorebookRows, shown.pageInDetail), StoredLorebookRows, actions.onRow)
}

@Composable
internal fun LorebooksContent(
  listing: Listing<ListedLorebook>,
  actions: LorebooksActions,
  shown: RowsShown,
  kindPicker: @Composable (edgePadding: Dp) -> Unit,
  modifier: Modifier = Modifier,
  focus: DeleteFocus = DeleteFocus(null) {},
  exports: Map<Uuid, ExportState> = emptyMap(),
) {
  val content = if (listing.loaded?.isEmpty() == true) {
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
    TopLevelContent.Items(
      nothingPicked,
      create = TitleCreate(actions.onCreate, label = Res.string.create, description = Res.string.create_lorebook),
      keyHints = KeyHints.Browse.takeIf { listing is Listing.Loaded },
    ) {
      LorebookRows(listing, actions, shown, focus, exports)
    }
  }
  TopLevelScreen(Destination.Library, content, modifier, kindPicker)
}

@Composable
private fun LorebookRows(
  listing: Listing<ListedLorebook>,
  actions: LorebooksActions,
  shown: RowsShown,
  focus: DeleteFocus,
  exports: Map<Uuid, ExportState>,
) {
  val inPane = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val density = if (inPane) ListDensity.Pane else ListDensity.Screen
  val spacing = GlorianaTheme.spacing
  val list = rememberKeyedList()
  val atWork = listing.rowsAtWork(StoredLorebookRows, shown.pageInDetail)
  val exported = listing.loaded.orEmpty().mapNotNull { listed -> exports[listed.item.id]?.let { listed to it } }
  val focusModifier = rememberFocusAfterDelete(listing, StoredLorebookRows.identity, focus, list)
  KeyedColumn(list, topLevelListPadding(inPane), Modifier.fillMaxSize()) {
    when (listing) {
      Listing.Loading -> item(key = "loading") { Skeleton { RowSkeletons() } }
      Listing.CouldNotLoad -> item(key = "error") {
        RetryNote(
          stringResource(Res.string.lorebooks_error),
          Res.string.lorebooks_error_detail,
          onRetry = actions.onRetry,
        )
      }
      is Listing.Loaded -> {
        rowDeleteNotes(atWork, StoredLorebookRows, actions.onRow)
        items(exported, key = { (listed) -> "export-${listed.item.id}" }) { (listed, export) ->
          LorebookExportNote(
            export,
            onExportAgain = { actions.onExport(listed) },
            onDismiss = { actions.onDismissExport(listed.item.id) },
            modifier = listMotion().padding(horizontal = drawnBoxInset(density)).padding(bottom = spacing.s8),
          )
        }
        items(listing.items, key = { it.item.id.toString() }) { listed ->
          LorebookRow(
            listed,
            selected = listed.item.id == shown.selected,
            density = density,
            actions = actions,
            export = exports[listed.item.id],
            modifier = listMotion().then(focusModifier(listed.item.id.toString())),
          )
        }
        item(key = ADD_ROW_KEY) {
          AddRow(
            stringResource(Res.string.create_lorebook),
            actions.onCreate,
            listMotion()
              .padding(top = spacing.s8)
              .padding(horizontal = drawnBoxInset(density))
              .then(focusModifier(ADD_ROW_KEY)),
            density,
          )
        }
      }
    }
  }
}

@Composable
private fun LorebookRow(
  listed: ListedLorebook,
  selected: Boolean,
  density: ListDensity,
  actions: LorebooksActions,
  export: ExportState?,
  modifier: Modifier = Modifier,
) {
  val lorebook = listed.item
  ListRow(
    name = lorebook.name,
    line = RowLine.Plain(listedLine(lorebook.entryCount, lorebook.global, listed.places)),
    onClick = { actions.onOpen(lorebook.id) },
    modifier = modifier,
    selection = if (selected) RowSelection.Selected else RowSelection.Unselected,
    density = density,
    nameMark = { if (lorebook.global) Mark(stringResource(Res.string.everywhere_mark)) },
    trailing = {
      GlorianaMoreMenu(
        stringResource(Res.string.more_for, lorebook.name),
        listOf(
          exportMenuItem(export, hasChanges = false) { actions.onExport(listed) },
          deleteMenuItem(DefaultDeletion.Allowed, isDefault = false) {
            actions.onRow(StoredLorebookRows.askToDelete(listed))
          },
        ),
      )
    },
    avatar = { RowTile(Res.drawable.ic_menu_book, density) },
    shared = SharedItem.lorebook(lorebook.id),
  )
}
