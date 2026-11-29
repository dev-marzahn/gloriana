package dev.marzahn.gloriana.ui.personas

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.personas.Persona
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
import dev.marzahn.gloriana.ui.lists.DeleteFocus
import dev.marzahn.gloriana.ui.lists.ReorderRow
import dev.marzahn.gloriana.ui.lists.ReorderableColumn
import dev.marzahn.gloriana.ui.lists.ReorderableList
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.lists.RowAtWork
import dev.marzahn.gloriana.ui.lists.RowDeleteQuestions
import dev.marzahn.gloriana.ui.lists.RowIdentity
import dev.marzahn.gloriana.ui.lists.RowSkeletons
import dev.marzahn.gloriana.ui.lists.RowState
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.lists.StoredRowMenu
import dev.marzahn.gloriana.ui.lists.StoredRows
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.lists.rememberReorderableList
import dev.marzahn.gloriana.ui.lists.rememberRowFocus
import dev.marzahn.gloriana.ui.lists.rowWorkNotes
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.lists.topLevelListInset
import dev.marzahn.gloriana.ui.lists.topLevelListPadding
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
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

private const val ADD_ROW_KEY = "add"

class PersonasActions(
  val onCreate: () -> Unit = {},
  val onOpen: (Uuid) -> Unit = {},
  val onRetry: () -> Unit = {},
  val onRow: (RowAction) -> Unit = {},
)

@Composable
fun PersonasLibrary(kindPicker: @Composable () -> Unit, modifier: Modifier = Modifier) {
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
  RowDeleteQuestions(listing.rowsAtWork(shown.pageInDetail), StoredPersonas, actions.onRow)
}

private val StoredPersonas = StoredRows(
  RowIdentity<Persona>(Persona::id) { it.fields.name },
  PersonaDeletion,
) { persona, work, onConfirm, onDismiss -> PersonaDeleteQuestion(work, persona.fields.name, onConfirm, onDismiss) }

private fun PersonasListing.rowsAtWork(pageInDetail: Uuid?): List<RowAtWork<Persona>> = when (this) {
  is PersonasListing.Loaded -> StoredPersonas.atWork(personas, work, pageInDetail)
  PersonasListing.Loading, PersonasListing.CouldNotLoad -> emptyList()
}

@Composable
internal fun PersonasContent(
  listing: PersonasListing,
  actions: PersonasActions,
  shown: RowsShown,
  kindPicker: @Composable () -> Unit,
  moves: UserOrderMoves<*>,
  modifier: Modifier = Modifier,
  focus: DeleteFocus = DeleteFocus(null) {},
) {
  val nothingPicked = EmptyBlock(
    icon = Res.drawable.ic_person,
    heading = stringResource(Res.string.personas_nothing_picked),
    text = stringResource(Res.string.personas_nothing_picked_text),
  )
  val personas = (listing as? PersonasListing.Loaded)?.personas.orEmpty()
  val list = rememberReorderableList(moves, Uuid::toString)
  val reorder = list.control(stringResource(Res.string.library_kind_personas), personas.size)
  val content = TopLevelContent.Items(
    nothingPicked,
    topLevelListInset,
    onCreate = actions.onCreate,
    reorder = reorder,
  ) { header ->
    PersonaRows(listing, actions, shown, header, focus, list)
  }
  TopLevelScreen(Destination.Library, content, modifier, kindPicker)
}

@Composable
private fun PersonaRows(
  listing: PersonasListing,
  actions: PersonasActions,
  shown: RowsShown,
  header: @Composable () -> Unit,
  focus: DeleteFocus,
  list: ReorderableList,
) {
  val inPane = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val density = if (inPane) ListDensity.Pane else ListDensity.Screen
  val spacing = GlorianaTheme.spacing
  val focusModifier = rememberFocusAfterDelete(listing, focus, list)
  val personas = (listing as? PersonasListing.Loaded)?.personas.orEmpty()
  ReorderableColumn(
    list,
    personas,
    StoredPersonas.identity,
    topLevelListPadding(inPane),
    Modifier.fillMaxSize(),
  ) {
    item(key = "header", contentType = "header") { header() }
    when (listing) {
      PersonasListing.Loading -> item(key = "loading") { Skeleton { RowSkeletons() } }
      PersonasListing.CouldNotLoad -> item(key = "error") {
        RetryNote(
          stringResource(Res.string.personas_error),
          Res.string.personas_error_detail,
          onRetry = actions.onRetry,
        )
      }
      is PersonasListing.Loaded -> {
        rowWorkNotes(listing.rowsAtWork(shown.pageInDetail), StoredPersonas, actions.onRow)
        reorderableRows { persona, row ->
          PersonaRow(
            persona,
            RowState(persona.id == listing.defaultId, persona.id == shown.selected),
            density = density,
            row = row,
            actions = actions,
            modifier = row.modifier.then(focusModifier(persona.id.toString())),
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
private fun rememberFocusAfterDelete(
  listing: PersonasListing,
  focus: DeleteFocus,
  list: ReorderableList,
): (String) -> Modifier {
  val personas = (listing as? PersonasListing.Loaded)?.personas
  val deleted = focus.deleted?.takeIf { gone -> personas != null && personas.none { it.id == gone.id } }
  val target = deleted?.let { gone -> personas?.getOrNull(gone.index)?.id?.toString() ?: ADD_ROW_KEY }
  return rememberRowFocus(list, target) { deleted?.let(focus.onFocus) }
}

@Composable
private fun PersonaRow(
  persona: Persona,
  state: RowState,
  density: ListDensity,
  row: ReorderRow,
  actions: PersonasActions,
  modifier: Modifier = Modifier,
) {
  val fields = persona.fields
  ListRow(
    name = fields.name,
    line = fields.personaLabel.takeIf { it.isNotBlank() }?.let(RowLine::Plain),
    onClick = row.onClick { actions.onOpen(persona.id) },
    modifier = modifier,
    selection = state.selection,
    density = density,
    nameMark = { DefaultMark(state.isDefault) },
    trailing = row.trailing { StoredRowMenu(persona, state, StoredPersonas, actions.onRow) },
    avatar = row.avatar {
      Avatar(persona.id, fields.name, if (density == ListDensity.Pane) AvatarSize.ListPane else AvatarSize.List)
    },
  )
}
