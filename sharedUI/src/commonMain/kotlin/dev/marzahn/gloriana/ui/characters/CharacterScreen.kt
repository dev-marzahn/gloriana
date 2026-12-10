package dev.marzahn.gloriana.ui.characters

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.characters.CardFormat
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.ui.components.FullScreenAvatar
import dev.marzahn.gloriana.ui.files.proposedFileName
import dev.marzahn.gloriana.ui.files.rememberFileSaver
import dev.marzahn.gloriana.ui.itempages.ItemPageEffects
import dev.marzahn.gloriana.ui.itempages.NewItemLeaveCopy
import dev.marzahn.gloriana.ui.itempages.NewItemMessage
import dev.marzahn.gloriana.ui.itempages.PageLeaving
import dev.marzahn.gloriana.ui.itempages.leaveCopy
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.discard_character_title
import dev.marzahn.gloriana.ui.resources.discard_new_character
import dev.marzahn.gloriana.ui.resources.discard_new_character_unnamed
import dev.marzahn.gloriana.ui.resources.quit_name_new_character
import kotlinx.coroutines.flow.Flow
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

private val NewCharacterLeaveCopy = NewItemLeaveCopy(
  Res.string.discard_character_title,
  NewItemMessage.ByName(Res.string.discard_new_character_unnamed, Res.string.discard_new_character),
  Res.string.quit_name_new_character,
)

@Composable
fun CharacterScreen(
  route: CharacterPageRoute,
  modifier: Modifier = Modifier,
  viewModel: CharacterViewModel = koinViewModel(),
  exports: CharacterExports = koinInject(),
) {
  val navigator = LocalShellNavigator.current
  val storedId = (route.edited as? EditedCharacter.Stored)?.id
  val focus = remember { PageFocus() }
  DisposableEffect(viewModel, route.edited) {
    viewModel.show(route.edited)
    storedId?.let(exports.runs::pageShown)
    onDispose { storedId?.let(exports.runs::pageHidden) }
  }
  PageEffects(route, focus, viewModel.focus, viewModel.closeRequests)
  val state by viewModel.state.collectAsStateWithLifecycle()
  val shown = state as? CharacterPageState.Shown
  ItemPageEffects(
    destination = route.from.destination,
    route = route,
    shownRoute = shown?.edited?.let(route.from::pageOf),
    leaving = PageLeaving(
      copy = shown?.let { leaveCopy(it.stored?.character?.fields?.name, it.copy.name, NewCharacterLeaveCopy) },
      losesEdits = { viewModel.losesEditsOnLeave(route.edited) },
      discard = { viewModel.discard(route.edited) },
    ),
    onClose = { viewModel.closed(route.edited) },
  )
  var exporting by rememberSaveable { mutableStateOf(false) }
  var enlarged by rememberSaveable { mutableStateOf(false) }
  val exportCard = rememberCardExport(exports, storedId)
  val actions = PageActions(
    onBack = { navigator.pop(route.from.destination) },
    onRetry = viewModel::retry,
    onReloadUnreadPage = viewModel::reloadUnreadPage,
    onExport = { exporting = true },
    onDismissExportNote = { storedId?.let(exports.runs::dismiss) },
    onAvatar = { enlarged = true },
    onDelete = { storedId?.let(viewModel.deletion::ask) },
    onSave = viewModel::save,
    onEdit = viewModel::edit,
    onAddGreeting = viewModel::addGreeting,
    onPickAvatar = viewModel::pickAvatar,
  )
  CharacterContent(state, actions, modifier, route.from, focus)
  PageDeleteSheet(state, viewModel.deletion)
  shown?.stored?.character?.let { character ->
    if (exporting) {
      ExportSheet(character, onChoose = { format ->
        exporting = false
        exportCard(character, format)
      }, onDismiss = { exporting = false })
    }
  }
  val path = shown?.avatarPath
  if (enlarged && path != null) FullScreenAvatar(shown.copy.name, path) { enlarged = false }
}

@Composable
private fun PageEffects(
  route: CharacterPageRoute,
  focus: PageFocus,
  focusRequests: Flow<FocusTarget>,
  closeRequests: Flow<Unit>,
) {
  val navigator = LocalShellNavigator.current
  LaunchedEffect(focusRequests) { focusRequests.collect { focus.of(it).show() } }
  LaunchedEffect(closeRequests) {
    closeRequests.collect { navigator.closeWithoutAsking(route.from.destination, route) }
  }
}

@Composable
private fun PageDeleteSheet(state: CharacterPageState, deletion: CharacterDeletion) {
  val deletable: Deletable? = when (state) {
    is CharacterPageState.CouldNotLoad -> state
    is CharacterPageState.Shown -> state.stored
    CharacterPageState.Loading, CharacterPageState.Gone, CharacterPageState.LorebooksNotLoaded -> null
  }
  if (deletable != null && deletable.delete.asking) {
    val deleteActions = DeleteActions(deletion::pick, { deletion.confirm(deletable.subject.id, it) }, deletion::cancel)
    DeleteSheet(deletable.subject, deletable.delete, deleteActions)
  }
}

@Composable
private fun rememberCardExport(exports: CharacterExports, storedId: Uuid?): (Character, CardFormat) -> Unit {
  var pendingFormat by rememberSaveable { mutableStateOf<CardFormat?>(null) }
  val saver = rememberFileSaver { target ->
    pendingFormat?.let { format -> storedId?.let { exports.start(it, format, target) } }
  }
  return { character, format ->
    pendingFormat = format
    saver.choose(proposedFileName(character.fields.name, format.savedFileType), format.savedFileType)
  }
}
