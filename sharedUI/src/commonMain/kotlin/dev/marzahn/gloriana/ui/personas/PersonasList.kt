package dev.marzahn.gloriana.ui.personas

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.Avatar
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.components.markedDefaultId
import dev.marzahn.gloriana.ui.lists.ADD_ROW_KEY
import dev.marzahn.gloriana.ui.lists.DeleteFocus
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.ReorderRow
import dev.marzahn.gloriana.ui.lists.ReorderableColumn
import dev.marzahn.gloriana.ui.lists.ReorderableList
import dev.marzahn.gloriana.ui.lists.RowDeleteQuestions
import dev.marzahn.gloriana.ui.lists.RowIdentity
import dev.marzahn.gloriana.ui.lists.RowSkeletons
import dev.marzahn.gloriana.ui.lists.RowState
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.lists.StoredRowMenu
import dev.marzahn.gloriana.ui.lists.StoredRows
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.lists.loaded
import dev.marzahn.gloriana.ui.lists.rememberFocusAfterDelete
import dev.marzahn.gloriana.ui.lists.rememberReorderableList
import dev.marzahn.gloriana.ui.lists.rowWorkNotes
import dev.marzahn.gloriana.ui.lists.rowsAtWork
import dev.marzahn.gloriana.ui.lists.topLevelListPadding
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create_persona
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.personas_error
import dev.marzahn.gloriana.ui.resources.personas_error_detail
import dev.marzahn.gloriana.ui.resources.personas_nothing_picked
import dev.marzahn.gloriana.ui.resources.personas_nothing_picked_text
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

@Composable
fun PersonasLibrary(kindPicker: @Composable (edgePadding: Dp) -> Unit, modifier: Modifier = Modifier) {
  val viewModel: PersonasViewModel = koinViewModel()
  val listing by viewModel.listing.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val ids: IdFactory = koinInject()
  val actions = PersonasActions(
    onCreate = { navigator.createPersona(ids) },
    onOpen = navigator::pickPersona,
    onRetry = viewModel::retry,
    onRow = viewModel.onStored::on,
  )
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val deleted by viewModel.lastDeleted.collectAsStateWithLifecycle()
  val focus = DeleteFocus(deleted, viewModel::focused)
  val shown = RowsShown(navigator.shownPersona(), navigator.personaPageInDetail()).onlyOnWorkbench(onWorkbench)
  PersonasContent(listing, actions, shown, kindPicker, viewModel.moves, modifier, focus)
  RowDeleteQuestions(listing.rowsAtWork(StoredPersonas, shown.pageInDetail), StoredPersonas, actions.onRow)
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
  actions: PersonasActions,
  shown: RowsShown,
  kindPicker: @Composable (edgePadding: Dp) -> Unit,
  moves: UserOrderMoves<*>,
  modifier: Modifier = Modifier,
  focus: DeleteFocus = DeleteFocus(null) {},
) {
  val nothingPicked = EmptyBlock(
    icon = Res.drawable.ic_person,
    heading = stringResource(Res.string.personas_nothing_picked),
    text = stringResource(Res.string.personas_nothing_picked_text),
  )
  val personas = listing.loaded.orEmpty()
  val list = rememberReorderableList(moves, Uuid::toString)
  val reorder = list.control(stringResource(Res.string.library_kind_personas), personas.size)
  val content = TopLevelContent.Items(
    nothingPicked,
    onCreate = actions.onCreate,
    reorder = reorder,
    keyHints = list.keyHints(hasItems = personas.isNotEmpty()),
    scroll = list.listState,
  ) {
    PersonaRows(listing, actions, shown, focus, list)
  }
  TopLevelScreen(Destination.Library, content, modifier, kindPicker)
}

@Composable
private fun PersonaRows(
  listing: Listing<PersonaItem>,
  actions: PersonasActions,
  shown: RowsShown,
  focus: DeleteFocus,
  list: ReorderableList,
) {
  val inPane = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val density = if (inPane) ListDensity.Pane else ListDensity.Screen
  val spacing = GlorianaTheme.spacing
  val focusModifier = rememberFocusAfterDelete(listing, StoredPersonas.identity, focus, list)
  val personas = listing.loaded.orEmpty()
  ReorderableColumn(
    list,
    personas,
    StoredPersonas.identity,
    topLevelListPadding(inPane),
    Modifier.fillMaxSize(),
  ) {
    when (listing) {
      Listing.Loading -> item(key = "loading") { Skeleton { RowSkeletons() } }
      Listing.CouldNotLoad -> item(key = "error") {
        RetryNote(
          stringResource(Res.string.personas_error),
          Res.string.personas_error_detail,
          onRetry = actions.onRetry,
        )
      }
      is Listing.Loaded -> {
        val markedDefaultId = listing.items.markedDefaultId(listing.defaultId, PersonaItem::id) {
          it.persona.fields.name
        }
        rowWorkNotes(listing.rowsAtWork(StoredPersonas, shown.pageInDetail), StoredPersonas, actions.onRow)
        reorderableRows { item, row ->
          PersonaRow(
            item,
            RowState(item.id == listing.defaultId, item.id == markedDefaultId, item.id == shown.selected),
            density = density,
            row = row,
            actions = actions,
            modifier = row.modifier.then(focusModifier(item.id.toString())),
          )
        }
        if (!reordering) {
          item(key = ADD_ROW_KEY) {
            AddRow(
              stringResource(Res.string.create_persona),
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
  val fields = item.persona.fields
  ListRow(
    name = fields.name,
    line = fields.personaLabel.takeIf { it.isNotBlank() }?.let(RowLine::Plain),
    onClick = row.onClick { actions.onOpen(item.id) },
    modifier = modifier,
    selection = state.selection,
    density = density,
    nameMark = { DefaultMark(state.showDefaultMark) },
    trailing = row.trailing { StoredRowMenu(item, state, StoredPersonas, actions.onRow) },
    avatar = row.avatar {
      Avatar(
        item.id,
        fields.name,
        if (density == ListDensity.Pane) AvatarSize.ListPane else AvatarSize.List,
        avatarPath = item.avatarPath,
      )
    },
    shared = SharedItem.persona(item.id),
  )
}
