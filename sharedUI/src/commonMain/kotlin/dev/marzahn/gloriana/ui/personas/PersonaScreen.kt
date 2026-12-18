package dev.marzahn.gloriana.ui.personas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.components.Avatar
import dev.marzahn.gloriana.ui.components.AvatarImageFiles
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.FullScreenAvatar
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.components.NotSavedCopy
import dev.marzahn.gloriana.ui.components.NotSavedNote
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.PinnedActions
import dev.marzahn.gloriana.ui.components.RefusedAsDefaultCopy
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.SaveButton
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.files.FilePickerFactory
import dev.marzahn.gloriana.ui.folders.FolderMoveItem
import dev.marzahn.gloriana.ui.folders.ItemFolderMoveOverlays
import dev.marzahn.gloriana.ui.itempages.FocusOnceWhenNew
import dev.marzahn.gloriana.ui.itempages.ItemPageEffects
import dev.marzahn.gloriana.ui.itempages.NewItemLeaveCopy
import dev.marzahn.gloriana.ui.itempages.NewItemMessage
import dev.marzahn.gloriana.ui.itempages.PageLeaving
import dev.marzahn.gloriana.ui.itempages.leaveCopy
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.FavouriteHeaderToggle
import dev.marzahn.gloriana.ui.lists.ItemDeleteQuestion
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.ItemWorkNotes
import dev.marzahn.gloriana.ui.lists.deleteMenuItem
import dev.marzahn.gloriana.ui.lists.makeDefaultMenuItem
import dev.marzahn.gloriana.ui.lorebooks.attach.LorebooksNotLoadedNote
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_personas
import dev.marzahn.gloriana.ui.resources.delete_persona_chats
import dev.marzahn.gloriana.ui.resources.discard_new_persona
import dev.marzahn.gloriana.ui.resources.discard_new_persona_unnamed
import dev.marzahn.gloriana.ui.resources.discard_persona_title
import dev.marzahn.gloriana.ui.resources.folder_all_personas
import dev.marzahn.gloriana.ui.resources.folder_at_top_personas
import dev.marzahn.gloriana.ui.resources.folder_move_to
import dev.marzahn.gloriana.ui.resources.ic_drive_file_move
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.new_persona
import dev.marzahn.gloriana.ui.resources.not_saved_detail
import dev.marzahn.gloriana.ui.resources.not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.persona_default_cant_delete
import dev.marzahn.gloriana.ui.resources.persona_delete_text
import dev.marzahn.gloriana.ui.resources.persona_delete_text_no_chats
import dev.marzahn.gloriana.ui.resources.persona_error
import dev.marzahn.gloriana.ui.resources.persona_error_detail
import dev.marzahn.gloriana.ui.resources.persona_refused_default
import dev.marzahn.gloriana.ui.resources.persona_refused_default_detail
import dev.marzahn.gloriana.ui.resources.quit_name_new_persona
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

internal val PersonaDeletion = DefaultDeletion.Refused(
  Res.string.persona_default_cant_delete,
  RefusedAsDefaultCopy(Res.string.persona_refused_default, Res.string.persona_refused_default_detail),
)

private val PersonaSaveFailures =
  NotSavedCopy.forANamedItem(Res.string.not_saved_storage_detail, Res.string.not_saved_detail)

private val NewPersonaLeaveCopy = NewItemLeaveCopy(
  Res.string.discard_persona_title,
  NewItemMessage.ByName(Res.string.discard_new_persona_unnamed, Res.string.discard_new_persona),
  Res.string.quit_name_new_persona,
)

@Composable
fun PersonaScreen(route: PersonaRoute, modifier: Modifier = Modifier) {
  val viewModel: PersonaViewModel = koinViewModel()
  val navigator = LocalShellNavigator.current
  val sessions: PersonaSessions = koinInject()
  val pickerFactory: FilePickerFactory = koinInject()
  val nameFocus = remember { FocusRequester() }
  var enlarged by rememberSaveable { mutableStateOf(false) }
  val avatarPicker = pickerFactory.rememberPicker(AvatarImageFiles) { files ->
    files.firstOrNull()?.let { viewModel.on(PersonaIntent.PickAvatar(it)) }
  }
  LaunchedEffect(viewModel, route) { viewModel.show(route) }
  LaunchedEffect(viewModel) { viewModel.focusName.collect { nameFocus.requestFocus() } }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val knownTags by viewModel.knownTags.collectAsStateWithLifecycle()
  val isFavourite by viewModel.isFavourite.collectAsStateWithLifecycle()
  val currentFolderId by viewModel.currentFolderId.collectAsStateWithLifecycle()
  val favouriteAnnouncement by viewModel.favouriteAnnouncement.collectAsStateWithLifecycle()
  var movingToFolder by rememberSaveable { mutableStateOf(false) }
  val shown = state as? PersonaPageState.Shown
  ItemPageEffects(
    destination = route.from.destination,
    route = route,
    shownRoute = shown?.route,
    leaving = PageLeaving(
      copy = shown?.let { leaveCopy(it.stored?.persona?.fields?.name, it.fields.name, NewPersonaLeaveCopy) },
      losesEdits = viewModel::losesEditsOnLeave,
      discard = { sessions.discard(route.edited) },
    ),
    onClose = { sessions.closed(route.edited) },
    gone = state == PersonaPageState.Gone,
  )
  val actions = PersonaPageActions(
    onBack = { navigator.pop(route.from.destination) },
    onIntent = viewModel::on,
    onAvatar = { enlarged = true },
    onChooseAvatar = avatarPicker::pick,
    onToggleFavourite = { shown?.stored?.persona?.let { viewModel.toggleFavourite(it.id, it.fields.name) } },
    onMoveToFolder = { movingToFolder = true },
  )
  PersonaPageContent(
    state, actions, nameFocus, modifier, route.from, route.folderName, knownTags, isFavourite, favouriteAnnouncement,
  )
  shown?.let { page ->
    PersonaScreenOverlays(
      page, viewModel, currentFolderId, enlarged, movingToFolder,
      onCloseAvatar = { enlarged = false },
      onDismissMove = { movingToFolder = false },
    )
  }
}

@Composable
private fun PersonaScreenOverlays(
  page: PersonaPageState.Shown,
  viewModel: PersonaViewModel,
  currentFolderId: Uuid?,
  enlarged: Boolean,
  movingToFolder: Boolean,
  onCloseAvatar: () -> Unit,
  onDismissMove: () -> Unit,
) {
  PersonaDeleteQuestion(
    page.session.work,
    page.savedName,
    onConfirm = { viewModel.on(PersonaIntent.ConfirmDelete) },
    onDismiss = { viewModel.on(PersonaIntent.CancelDelete) },
  )
  page.avatarPath?.let { path ->
    if (enlarged) FullScreenAvatar(page.displayName(), path, onClose = onCloseAvatar)
  }
  val storedPersona = page.stored?.persona ?: return
  ItemFolderMoveOverlays(
    item = FolderMoveItem(storedPersona.id, storedPersona.fields.name),
    currentFolderId = currentFolderId,
    mover = viewModel.folders,
    movingToFolder = movingToFolder,
    onDismissMove = onDismissMove,
  )
}

@Composable
internal fun PersonaPageContent(
  state: PersonaPageState,
  actions: PersonaPageActions,
  nameFocus: FocusRequester,
  modifier: Modifier = Modifier,
  from: LibraryPageFrom = LibraryPageFrom.Library,
  folderName: String? = null,
  knownTags: List<TagWithCount> = emptyList(),
  isFavourite: Boolean = false,
  favouriteAnnouncement: String? = null,
) {
  FocusOnceWhenNew(state.isNew, nameFocus)
  val back = if (from == LibraryPageFrom.Library && folderName != null) {
    PageBack(folderName, actions.onBack)
  } else {
    from.back(Res.string.back_to_personas, actions.onBack)
  }
  val shown = state as? PersonaPageState.Shown
  DetailPage(
    back = back,
    modifier = modifier,
    header = shown?.let { page -> { Header(page, actions, isFavourite, favouriteAnnouncement) } },
    pinnedActions = shown?.let { page ->
      PinnedActions(noticeKey = page.outcomeKey()) {
        SaveButton(page.session.isSaving, page.canSave, { actions.onIntent(PersonaIntent.Save) })
      }
    },
  ) {
    when (state) {
      PersonaPageState.Loading, PersonaPageState.Gone -> DetailSkeleton(SkeletonHeader.Tile, buttons = 0)
      PersonaPageState.CouldNotLoad ->
        RetryNote(stringResource(Res.string.persona_error), Res.string.persona_error_detail) {
          actions.onIntent(PersonaIntent.Retry)
        }
      PersonaPageState.LorebooksNotLoaded -> LorebooksNotLoadedNote { actions.onIntent(PersonaIntent.Retry) }
      is PersonaPageState.Shown -> {
        Outcome(state, actions.onIntent)
        PersonaPanels(state, PersonaFieldEditing(nameFocus, actions.onIntent, actions.onChooseAvatar, knownTags))
      }
    }
  }
}

private data class PersonaNoticeKey(
  val notSaved: SaveFailure?,
  val notDeleted: NotDeleted?,
  val notMadeDefault: Boolean,
)

private fun PersonaPageState.Shown.outcomeKey(): PersonaNoticeKey? {
  val notDeleted = session.work.notDeleted
  val notMadeDefault = session.work.notMadeDefault
  return if (session.notSaved != null || notDeleted != null || notMadeDefault) {
    PersonaNoticeKey(session.notSaved, notDeleted, notMadeDefault)
  } else {
    null
  }
}

@Composable
private fun PersonaPageState.Shown.displayName(): String =
  shownName.ifBlank { stringResource(Res.string.new_persona) }

@Composable
private fun Header(
  page: PersonaPageState.Shown,
  actions: PersonaPageActions,
  isFavourite: Boolean,
  favouriteAnnouncement: String?,
) {
  val shownName = page.shownName
  val fullScreenName = page.displayName()
  DetailHeader(
    tile = {
      Avatar(
        page.route.avatarId,
        shownName,
        AvatarSize.Header,
        avatarPath = page.avatarPath,
        fullScreenName = fullScreenName,
        onOpenFullScreen = actions.onAvatar,
      )
    },
    name = PageName.of(shownName, stringResource(Res.string.new_persona)),
    meta = {
      if (page.stored == null) {
        Text(
          stringResource(Res.string.not_saved_yet),
          style = GlorianaTheme.type.material.bodyMedium,
          color = GlorianaTheme.colors.textMuted,
        )
      }
      DefaultMark(page.showDefaultMark)
    },
    shared = page.stored?.persona?.id?.let(SharedItem::persona),
    actions = {
      if (page.stored != null) {
        Row {
          FavouriteHeaderToggle(isFavourite, favouriteAnnouncement, actions.onToggleFavourite)
          PersonaMoreMenu(page, actions)
        }
      }
    },
  )
}

@Composable
private fun PersonaMoreMenu(page: PersonaPageState.Shown, actions: PersonaPageActions) {
  GlorianaMoreMenu(
    stringResource(Res.string.more_for, page.savedName),
    listOfNotNull(
      makeDefaultMenuItem(page.isDefault) { actions.onIntent(PersonaIntent.MakeDefault) },
      MenuItem(stringResource(Res.string.folder_move_to), Res.drawable.ic_drive_file_move, actions.onMoveToFolder),
      deleteMenuItem(PersonaDeletion, page.isDefault) { actions.onIntent(PersonaIntent.AskToDelete) },
    ),
  )
}

@Composable
private fun Outcome(page: PersonaPageState.Shown, onIntent: (PersonaIntent) -> Unit) {
  val session = page.session
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    session.notSaved?.let { failure ->
      NotSavedNote(failure, PersonaSaveFailures, page.fields.name.trim().ifEmpty { page.savedName })
    }
    ItemWorkNotes(
      session.work,
      page.savedName,
      PersonaDeletion,
      onMakeDefault = { onIntent(PersonaIntent.MakeDefault) },
      onAskToDelete = { onIntent(PersonaIntent.AskToDelete) },
    )
  }
}

@Composable
internal fun PersonaDeleteQuestion(work: ItemWork, name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
  ItemDeleteQuestion(
    work,
    name,
    lines = { impact ->
      when (impact) {
        DeleteImpact.NoChats -> listOf(stringResource(Res.string.persona_delete_text_no_chats, name))
        DeleteImpact.Unknown, is DeleteImpact.LeavesChats ->
          listOf(stringResource(Res.string.persona_delete_text, name))
        is DeleteImpact.MovesChats -> listOf(
          stringResource(Res.string.persona_delete_text, name),
          pluralStringResource(Res.plurals.delete_persona_chats, impact.chats, impact.chats, impact.to),
        )
      }
    },
    onConfirm = onConfirm,
    onDismiss = onDismiss,
  )
}
