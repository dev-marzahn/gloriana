package dev.marzahn.gloriana.ui.settings.shortcuts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.AddRowSize
import dev.marzahn.gloriana.ui.components.BackButton
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.EmptyAction
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.EmptyState
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.components.pushedPageTopPadding
import dev.marzahn.gloriana.ui.lists.ADD_ROW_KEY
import dev.marzahn.gloriana.ui.lists.DeleteFocus
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.ReorderRow
import dev.marzahn.gloriana.ui.lists.ReorderableColumn
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.lists.RowDeleteQuestions
import dev.marzahn.gloriana.ui.lists.RowIdentity
import dev.marzahn.gloriana.ui.lists.RowSkeletons
import dev.marzahn.gloriana.ui.lists.StoredRows
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.lists.deleteMenuItem
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.lists.loaded
import dev.marzahn.gloriana.ui.lists.rememberFocusAfterDelete
import dev.marzahn.gloriana.ui.lists.rememberReorderableList
import dev.marzahn.gloriana.ui.lists.rowDeleteNotes
import dev.marzahn.gloriana.ui.lists.rowsAtWork
import dev.marzahn.gloriana.ui.lists.topLevelListInset
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.PinnedReorderHeader
import dev.marzahn.gloriana.ui.navigation.ReorderControl
import dev.marzahn.gloriana.ui.navigation.ReorderHint
import dev.marzahn.gloriana.ui.navigation.TitleActions
import dev.marzahn.gloriana.ui.navigation.TitleControls
import dev.marzahn.gloriana.ui.navigation.TitleCreate
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_settings
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_shortcut_button
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_smart_button
import dev.marzahn.gloriana.ui.resources.ic_smart_button_20
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.shortcut_buttons
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_empty
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_empty_text
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_error
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_error_detail
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_intro
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

private val StoredShortcuts = StoredRows(
  RowIdentity<ShortcutButton>(ShortcutButton::id) { it.fields.label },
  DefaultDeletion.Allowed,
) { button, work, onConfirm, onDismiss -> ShortcutDeleteQuestion(work, button.fields.label, onConfirm, onDismiss) }

class ShortcutButtonsActions(
  val onBack: () -> Unit = {},
  val onCreate: () -> Unit = {},
  val onOpen: (Uuid) -> Unit = {},
  val onRetry: () -> Unit = {},
  val onRow: (RowAction.Delete) -> Unit = {},
)

@Composable
fun ShortcutButtonsScreen(modifier: Modifier = Modifier) {
  val viewModel: ShortcutButtonsViewModel = koinViewModel()
  val listing by viewModel.listing.collectAsStateWithLifecycle()
  val deleted by viewModel.lastDeleted.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val ids: IdFactory = koinInject()
  val actions = ShortcutButtonsActions(
    onBack = { navigator.pop(Destination.Settings) },
    onCreate = { navigator.createShortcutButton(ids) },
    onOpen = navigator::openShortcutButton,
    onRetry = viewModel::retry,
    onRow = viewModel::on,
  )
  ShortcutButtonsContent(listing, actions, viewModel.moves, modifier, DeleteFocus(deleted, viewModel::focused))
  RowDeleteQuestions(listing.rowsAtWork(StoredShortcuts, pageInDetail = null), StoredShortcuts, actions.onRow)
}

@Composable
internal fun ShortcutButtonsContent(
  listing: Listing<ShortcutButton>,
  actions: ShortcutButtonsActions,
  moves: UserOrderMoves<*>,
  modifier: Modifier = Modifier,
  focus: DeleteFocus = DeleteFocus(null) {},
) {
  val buttons = listing.loaded.orEmpty()
  val list = rememberReorderableList(moves, keyOf = Uuid::toString)
  val reorder = list.control(stringResource(Res.string.shortcut_buttons), buttons.size)
  val focusModifier = rememberFocusAfterDelete(listing, StoredShortcuts.identity, focus, list)
  val spacing = GlorianaTheme.spacing
  val gutter = GlorianaTheme.gutter
  val headerInset = gutter - topLevelListInset
  val activeReorder = reorder.takeIf { buttons.isNotEmpty() }
  val pinned = list.active
  val topPadding = pushedPageTopPadding()
  val listPadding = PaddingValues(
    start = topLevelListInset,
    end = topLevelListInset,
    top = if (pinned) 0.dp else topPadding,
    bottom = spacing.s16,
  )
  Column(modifier.fillMaxSize()) {
    if (pinned) {
      PinnedReorderHeader(list.listState, Modifier.padding(top = topPadding)) {
        ListHeader(actions, activeReorder, gutter)
      }
    }
    ReorderableColumn(list, buttons, StoredShortcuts.identity, listPadding, Modifier.weight(1f).fillMaxWidth()) {
      if (!pinned) {
        item(key = "header", contentType = "header") { ListHeader(actions, activeReorder, headerInset) }
      }
      when (listing) {
        Listing.Loading -> item(key = "loading") { Skeleton { RowSkeletons() } }
        Listing.CouldNotLoad -> item(key = "error") {
          RetryNote(
            stringResource(Res.string.shortcut_buttons_error),
            Res.string.shortcut_buttons_error_detail,
            Modifier.padding(horizontal = headerInset),
            onRetry = actions.onRetry,
          )
        }
        is Listing.Loaded -> {
          rowDeleteNotes(listing.rowsAtWork(StoredShortcuts, pageInDetail = null), StoredShortcuts, actions.onRow)
          reorderableRows { button, row ->
            ShortcutRow(button, row, actions, row.modifier.then(focusModifier(button.id.toString())))
          }
          if (!reordering) {
            item(key = ADD_ROW_KEY) { AddOrEmpty(buttons.isEmpty(), actions.onCreate, focusModifier(ADD_ROW_KEY)) }
          }
        }
      }
    }
  }
}

@Composable
private fun ListHeader(
  actions: ShortcutButtonsActions,
  reorder: ReorderControl?,
  inset: Dp,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  Column(
    modifier.fillMaxWidth().padding(start = inset, end = inset, bottom = spacing.s16),
    verticalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    if (!onWorkbench) {
      BackButton(stringResource(Res.string.back_to_settings), actions.onBack)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        stringResource(Res.string.shortcut_buttons),
        Modifier.weight(1f),
        style = type.headlineLarge,
        color = colors.text,
      )
      TitleActions(
        TitleControls(
          TitleCreate(actions.onCreate, label = Res.string.create, description = Res.string.create_shortcut_button),
          reorder = reorder,
        ),
        ButtonSize.S,
      )
    }
    Text(stringResource(Res.string.shortcut_buttons_intro), style = type.bodyMedium, color = colors.textMuted)
    if (reorder?.active == true) ReorderHint(withKeys = onWorkbench, inset = 0.dp, gapBelow = spacing.s8)
  }
}

@Composable
private fun LazyItemScope.AddOrEmpty(empty: Boolean, onCreate: () -> Unit, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  if (empty) {
    EmptyState(
      EmptyBlock(
        Res.drawable.ic_smart_button,
        stringResource(Res.string.shortcut_buttons_empty),
        stringResource(Res.string.shortcut_buttons_empty_text),
        EmptyAction(stringResource(Res.string.create), Res.drawable.ic_add_20, onCreate, enabled = true),
      ),
      Modifier.fillMaxWidth().padding(vertical = spacing.s24),
      actionModifier = modifier,
    )
  } else {
    AddRow(
      stringResource(Res.string.create_shortcut_button),
      onCreate,
      AddRowSize.M,
      Modifier.listMotion(this)
        .padding(top = spacing.s8)
        .padding(horizontal = drawnBoxInset(ListDensity.Screen))
        .then(modifier),
    )
  }
}

@Composable
private fun ShortcutRow(
  button: ShortcutButton,
  row: ReorderRow,
  actions: ShortcutButtonsActions,
  modifier: Modifier = Modifier,
) {
  val fields = button.fields
  ListRow(
    name = fields.label,
    line = RowLine.Plain(fields.textOnOneLine),
    onClick = row.onClick { actions.onOpen(button.id) },
    modifier = modifier,
    density = ListDensity.Screen,
    trailing = row.trailing {
      GlorianaMoreMenu(
        stringResource(Res.string.more_for, fields.label),
        listOf(
          deleteMenuItem(DefaultDeletion.Allowed, isDefault = false) {
            actions.onRow(RowAction.AskToDelete(button.id))
          },
        ),
      )
    },
    avatar = row.avatar { RowTile(Res.drawable.ic_smart_button_20, ListDensity.Screen) },
  )
}
