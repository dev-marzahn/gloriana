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
import dev.marzahn.gloriana.ui.folders.LibraryFolderController
import dev.marzahn.gloriana.ui.folders.MoveToFolderPicker
import dev.marzahn.gloriana.ui.folders.NewFolderSheet
import dev.marzahn.gloriana.ui.folders.createAndMoveItem
import dev.marzahn.gloriana.ui.itempages.ItemPageEffects
import dev.marzahn.gloriana.ui.itempages.NewItemLeaveCopy
import dev.marzahn.gloriana.ui.itempages.NewItemMessage
import dev.marzahn.gloriana.ui.itempages.PageLeaving
import dev.marzahn.gloriana.ui.itempages.leaveCopy
import dev.marzahn.gloriana.ui.library.folderErrorText
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.discard_character_title
import dev.marzahn.gloriana.ui.resources.discard_new_character
import dev.marzahn.gloriana.ui.resources.discard_new_character_unnamed
import dev.marzahn.gloriana.ui.resources.folder_all_characters
import dev.marzahn.gloriana.ui.resources.folder_at_top_characters
import dev.marzahn.gloriana.ui.resources.quit_name_new_character
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.stringResource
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
  val knownTags by viewModel.knownTags.collectAsStateWithLifecycle()
  val isFavourite by viewModel.isFavourite.collectAsStateWithLifecycle()
  val currentFolderId by viewModel.currentFolderId.collectAsStateWithLifecycle()
  val favouriteAnnouncement by viewModel.favouriteAnnouncement.collectAsStateWithLifecycle()
  val shown = state as? CharacterPageState.Shown
  ItemPageEffects(
    destination = route.from.destination,
    route = route,
    shownRoute = shown?.edited?.page(route.from),
    leaving = PageLeaving(
      copy = shown?.let { leaveCopy(it.stored?.character?.fields?.name, it.copy.name, NewCharacterLeaveCopy) },
      losesEdits = { viewModel.losesEditsOnLeave(route.edited) },
      discard = { viewModel.discard(route.edited) },
    ),
    onClose = { viewModel.closed(route.edited) },
  )
  var exporting by rememberSaveable { mutableStateOf(false) }
  var enlarged by rememberSaveable { mutableStateOf(false) }
  var movingToFolder by rememberSaveable { mutableStateOf(false) }
  val actions = characterPageActions(
    viewModel,
    exports,
    storedId,
    shown,
    onBack = { navigator.pop(route.from.destination) },
    onExport = { exporting = true },
    onAvatar = { enlarged = true },
    onMoveToFolder = { movingToFolder = true },
  )
  CharacterContent(
    state, actions, modifier, route.from, focus, route.folderName, knownTags, isFavourite, favouriteAnnouncement,
  )
  PageDeleteSheet(state, viewModel.deletion)
  CharacterPageOverlays(
    shown,
    currentFolderId,
    viewModel.folders,
    exports,
    storedId,
    exporting,
    onDismissExport = { exporting = false },
    movingToFolder,
    onDismissMove = { movingToFolder = false },
    enlarged,
    onDismissAvatar = { enlarged = false },
  )
}

private fun characterPageActions(
  viewModel: CharacterViewModel,
  exports: CharacterExports,
  storedId: Uuid?,
  shown: CharacterPageState.Shown?,
  onBack: () -> Unit,
  onExport: () -> Unit,
  onAvatar: () -> Unit,
  onMoveToFolder: () -> Unit,
) = PageActions(
  onBack = onBack,
  onRetry = viewModel::retry,
  onReloadUnreadPage = viewModel::reloadUnreadPage,
  onExport = onExport,
  onDismissExportNote = { storedId?.let(exports.runs::dismiss) },
  onAvatar = onAvatar,
  onDelete = { storedId?.let(viewModel.deletion::ask) },
  onSave = viewModel::save,
  onEdit = viewModel::edit,
  onAddGreeting = viewModel::addGreeting,
  onPickAvatar = viewModel::pickAvatar,
  onToggleFavourite = {
    shown?.stored?.character?.let { viewModel.toggleFavourite(it.id, it.fields.name) }
  },
  onMoveToFolder = onMoveToFolder,
)

@Composable
private fun CharacterPageOverlays(
  shown: CharacterPageState.Shown?,
  currentFolderId: Uuid?,
  folders: LibraryFolderController,
  exports: CharacterExports,
  storedId: Uuid?,
  exporting: Boolean,
  onDismissExport: () -> Unit,
  movingToFolder: Boolean,
  onDismissMove: () -> Unit,
  enlarged: Boolean,
  onDismissAvatar: () -> Unit,
) {
  val folderError by folders.dialogError.collectAsStateWithLifecycle()
  val folderBusy by folders.dialogBusy.collectAsStateWithLifecycle()
  var creatingFolderForMove by rememberSaveable { mutableStateOf(false) }
  val exportCard = rememberCardExport(exports, storedId)
  shown?.stored?.character?.let { character ->
    if (exporting) {
      ExportSheet(
        character,
        onChoose = { format ->
          onDismissExport()
          exportCard(character, format)
        },
        onDismiss = onDismissExport,
      )
    }
    if (movingToFolder) {
      val targets by remember(currentFolderId) {
        folders.moveTargets(currentFolderId)
      }.collectAsStateWithLifecycle(emptyList())
      MoveToFolderPicker(
        subjectName = character.fields.name,
        rootLabel = stringResource(Res.string.folder_all_characters),
        targets = targets,
        onPickFolder = { target ->
          onDismissMove()
          folders.moveItem(character.id, character.fields.name, target.folder)
        },
        onNewFolder = {
          onDismissMove()
          folders.clearError()
          creatingFolderForMove = true
        },
        onDismiss = onDismissMove,
      )
    }
    if (creatingFolderForMove) {
      NewFolderSheet(
        subtitle = stringResource(Res.string.folder_at_top_characters),
        error = folderErrorText(folderError),
        busy = folderBusy,
        onNameChange = folders::clearError,
        onCreate = { name ->
          folders.createAndMoveItem(character.id, character.fields.name, name) {
            creatingFolderForMove = false
          }
        },
        onDismiss = {
          folders.clearError()
          creatingFolderForMove = false
        },
      )
    }
  }
  val path = shown?.avatarPath
  if (enlarged && path != null) FullScreenAvatar(shown.copy.name, path, onDismissAvatar)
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
