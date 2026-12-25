package dev.marzahn.gloriana.ui.characters

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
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
import dev.marzahn.gloriana.ui.folders.FolderMoveItem
import dev.marzahn.gloriana.ui.folders.ItemFolderMoveOverlays
import dev.marzahn.gloriana.ui.folders.ItemFolderMover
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
  sessions: CharacterSessions = koinInject(),
) {
  val navigator = LocalShellNavigator.current
  val storedId = route.storedId
  val focus = remember { PageFocus() }
  DisposableEffect(viewModel, route.edited) {
    viewModel.show(route.edited)
    storedId?.let(exports.runs::pageShown)
    onDispose { storedId?.let(exports.runs::pageHidden) }
  }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val knownTags by viewModel.knownTags.collectAsStateWithLifecycle()
  val isFavourite by viewModel.isFavourite.collectAsStateWithLifecycle()
  val currentFolderId by viewModel.currentFolderId.collectAsStateWithLifecycle()
  val favouriteAnnouncement by viewModel.favouriteAnnouncement.collectAsStateWithLifecycle()
  val shown = state as? CharacterPageState.Shown
  val savedNew = route.edited is EditedCharacter.New && shown?.edited is EditedCharacter.Stored
  val closeAfterSave = savedNew && !route.from.showsStoredAfterFirstSave
  PageEffects(route, focus, viewModel.focus, viewModel.closeRequests, closeAfterSave)
  ItemPageEffects(
    destination = route.from.destination,
    route = route,
    shownRoute = shown?.edited?.page(route.from).takeIf { route.from.showsStoredAfterFirstSave },
    leaving = PageLeaving(
      copy = shown?.let { leaveCopy(it.stored?.character?.fields?.name, it.copy.name, NewCharacterLeaveCopy) },
      losesEdits = { sessions.current(route.edited).losesEditsOnLeave },
      discard = { sessions.discard(route.edited) },
    ),
    onClose = { sessions.closed(route.edited) },
  )
  val overlays = rememberCharacterOverlays()
  val actions = characterPageActions(viewModel, exports, route, overlays) { navigator.pop(route.from.destination) }
  CharacterContent(
    state, actions, modifier, route.from, focus, route.folderName, knownTags, isFavourite, favouriteAnnouncement,
  )
  PageDeleteSheet(state, viewModel.deletion)
  CharacterPageOverlays(shown, currentFolderId, viewModel.folders, exports, storedId, overlays)
}

private val CharacterPageRoute.storedId: Uuid? get() = (edited as? EditedCharacter.Stored)?.id

private class CharacterOverlays(
  exporting: MutableState<Boolean>,
  enlarged: MutableState<Boolean>,
  movingToFolder: MutableState<Boolean>,
) {
  var exporting by exporting
  var enlarged by enlarged
  var movingToFolder by movingToFolder
}

@Composable
private fun rememberCharacterOverlays(): CharacterOverlays {
  val exporting = rememberSaveable { mutableStateOf(false) }
  val enlarged = rememberSaveable { mutableStateOf(false) }
  val movingToFolder = rememberSaveable { mutableStateOf(false) }
  return remember { CharacterOverlays(exporting, enlarged, movingToFolder) }
}

private fun characterPageActions(
  viewModel: CharacterViewModel,
  exports: CharacterExports,
  route: CharacterPageRoute,
  overlays: CharacterOverlays,
  onBack: () -> Unit,
) = PageActions(
  onBack = onBack,
  onRetry = viewModel::retry,
  onReloadUnreadPage = viewModel::reloadUnreadPage,
  onExport = { overlays.exporting = true },
  onDismissExportNote = { route.storedId?.let(exports.runs::dismiss) },
  onAvatar = { overlays.enlarged = true },
  onDelete = { route.storedId?.let(viewModel.deletion::ask) },
  onSave = { viewModel.save(route.from) },
  onEdit = viewModel::edit,
  onChangeTags = viewModel::changeTags,
  onAddGreeting = viewModel::addGreeting,
  onPickAvatar = viewModel::pickAvatar,
  onToggleFavourite = viewModel::toggleFavourite,
  onMoveToFolder = { overlays.movingToFolder = true },
)

@Composable
private fun CharacterPageOverlays(
  shown: CharacterPageState.Shown?,
  currentFolderId: Uuid?,
  folders: ItemFolderMover,
  exports: CharacterExports,
  storedId: Uuid?,
  overlays: CharacterOverlays,
) {
  val exportCard = rememberCardExport(exports, storedId)
  shown?.stored?.character?.let { character ->
    if (overlays.exporting) {
      ExportSheet(
        character,
        onChoose = { format ->
          overlays.exporting = false
          exportCard(character, format)
        },
        onDismiss = { overlays.exporting = false },
      )
    }
    ItemFolderMoveOverlays(
      item = FolderMoveItem(character.id, character.fields.name),
      currentFolderId = currentFolderId,
      mover = folders,
      movingToFolder = overlays.movingToFolder,
      onDismissMove = { overlays.movingToFolder = false },
    )
  }
  val path = shown?.avatarPath
  if (overlays.enlarged && path != null) FullScreenAvatar(shown.copy.name, path) { overlays.enlarged = false }
}

@Composable
private fun PageEffects(
  route: CharacterPageRoute,
  focus: PageFocus,
  focusRequests: Flow<FocusTarget>,
  closeRequests: Flow<Unit>,
  closeAfterSave: Boolean,
) {
  val navigator = LocalShellNavigator.current
  LaunchedEffect(focusRequests) { focusRequests.collect { focus.of(it).show() } }
  LaunchedEffect(closeRequests) {
    closeRequests.collect { navigator.closeWithoutAsking(route.from.destination, route) }
  }
  SideEffect(closeAfterSave) {
    if (closeAfterSave) navigator.closeWithoutAsking(route.from.destination, route)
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
