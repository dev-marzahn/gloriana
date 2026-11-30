package dev.marzahn.gloriana.ui.characters

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.characters.CardFormat
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.ui.files.proposedFileName
import dev.marzahn.gloriana.ui.files.rememberFileSaver
import dev.marzahn.gloriana.ui.navigation.GuardUnsavedChanges
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.UnsavedPage
import dev.marzahn.gloriana.ui.navigation.showsAnywhere
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.changes_not_saved
import dev.marzahn.gloriana.ui.resources.discard_character_title
import dev.marzahn.gloriana.ui.resources.discard_new_character
import dev.marzahn.gloriana.ui.resources.discard_new_character_unnamed
import dev.marzahn.gloriana.ui.resources.discard_title
import dev.marzahn.gloriana.ui.resources.quit_name_new_character
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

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
  PageEffects(route, focus, viewModel.focus, viewModel.closeRequests, onClose = viewModel::closed)
  val state by viewModel.state.collectAsStateWithLifecycle()
  val shown = state as? CharacterPageState.Shown
  NewPageBecomesStored(route, shown)
  GuardLeaving(
    route,
    shown,
    losesEdits = { viewModel.losesEditsOnLeave(route.edited) },
    onDiscard = { viewModel.discard(route.edited) },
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
  onClose: (EditedCharacter) -> Unit,
) {
  val navigator = LocalShellNavigator.current
  val edited = route.edited
  val close by rememberUpdatedState(onClose)
  DisposableEffect(route) {
    onDispose {
      if (!navigator.showsAnywhere { it is CharacterPageRoute && it.edited == edited }) close(edited)
    }
  }
  LaunchedEffect(focusRequests) { focusRequests.collect { focus.of(it).requestFocus() } }
  LaunchedEffect(closeRequests) {
    closeRequests.collect { navigator.closeWithoutAsking(route.from.destination, route) }
  }
}

@Composable
private fun NewPageBecomesStored(route: CharacterPageRoute, shown: CharacterPageState.Shown?) {
  val navigator = LocalShellNavigator.current
  LaunchedEffect(shown?.edited) {
    val saved = shown?.edited as? EditedCharacter.Stored
    if (route is NewCharacterRoute && saved != null) {
      navigator.replaceWithoutAsking(route.from.destination, shown = route, with = CharacterRoute(saved.id))
    }
  }
}

@Composable
private fun GuardLeaving(
  route: CharacterPageRoute,
  shown: CharacterPageState.Shown?,
  losesEdits: () -> Boolean,
  onDiscard: () -> Unit,
) {
  val leaving = shown?.let { leaveCopy(it) }
  GuardUnsavedChanges(route, draft = route.edited) {
    leaving?.takeIf { losesEdits() }?.let { copy ->
      UnsavedPage(copy.title, copy.message, copy.quittingName, discard = onDiscard)
    }
  }
}

@Composable
private fun PageDeleteSheet(state: CharacterPageState, deletion: CharacterDeletion) {
  val deletable: Deletable? = when (state) {
    is CharacterPageState.CouldNotLoad -> state
    is CharacterPageState.Shown -> state.stored
    CharacterPageState.Loading, CharacterPageState.Gone -> null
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

private class LeaveCopy(val title: String, val message: String, val quittingName: String)

@Composable
private fun leaveCopy(page: CharacterPageState.Shown): LeaveCopy {
  val savedName = page.stored?.character?.fields?.name
  val typedName = page.copy.name.trim()
  return if (savedName != null) {
    LeaveCopy(
      title = stringResource(Res.string.discard_title),
      message = stringResource(Res.string.changes_not_saved, savedName),
      quittingName = savedName,
    )
  } else {
    LeaveCopy(
      title = stringResource(Res.string.discard_character_title),
      message = if (typedName.isEmpty()) {
        stringResource(Res.string.discard_new_character_unnamed)
      } else {
        stringResource(Res.string.discard_new_character, typedName)
      },
      quittingName = typedName.ifEmpty { stringResource(Res.string.quit_name_new_character) },
    )
  }
}
