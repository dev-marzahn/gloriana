package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.characters.CardFormat
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.ui.components.BackButton
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.NotDeletedNote
import dev.marzahn.gloriana.ui.components.NoteAction
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.components.SkeletonSurface
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.exportNote
import dev.marzahn.gloriana.ui.files.proposedFileName
import dev.marzahn.gloriana.ui.files.rememberFileSaver
import dev.marzahn.gloriana.ui.chats.StartChatButton
import dev.marzahn.gloriana.ui.navigation.GuardUnsavedChanges
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.UnsavedPage
import dev.marzahn.gloriana.ui.navigation.showsAnywhere
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.avatar_full_screen
import dev.marzahn.gloriana.ui.resources.changes_not_saved
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.delete_this_character
import dev.marzahn.gloriana.ui.resources.delete_unread_failed
import dev.marzahn.gloriana.ui.resources.delete_unread_failed_detail
import dev.marzahn.gloriana.ui.resources.discard_title
import dev.marzahn.gloriana.ui.resources.edit
import dev.marzahn.gloriana.ui.resources.export
import dev.marzahn.gloriana.ui.resources.export_again
import dev.marzahn.gloriana.ui.resources.exporting
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.resources.ic_file_save_20
import dev.marzahn.gloriana.ui.resources.ic_more_horiz
import dev.marzahn.gloriana.ui.resources.more
import dev.marzahn.gloriana.ui.resources.not_available_yet
import dev.marzahn.gloriana.ui.resources.page_error
import dev.marzahn.gloriana.ui.resources.page_error_detail
import dev.marzahn.gloriana.ui.resources.pronouns_of
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

private val HeaderAvatar = 56.dp
private val SkeletonName = 160.dp
private val SkeletonMeta = 100.dp
private val SkeletonActions = 40.dp
private val SkeletonPanel = 200.dp

class PageActions(
  val onBack: () -> Unit = {},
  val onRetry: () -> Unit = {},
  val onReloadUnreadPage: () -> Unit = {},
  val onExport: () -> Unit = {},
  val onDismissExportNote: () -> Unit = {},
  val onAvatar: () -> Unit = {},
  val onDelete: () -> Unit = {},
  val onPronoun: (PronounForm, String) -> Unit = { _, _ -> },
  val onSavePronouns: () -> Unit = {},
)

@Composable
fun CharacterScreen(
  route: CharacterRoute,
  modifier: Modifier = Modifier,
  viewModel: CharacterViewModel = koinViewModel(),
) {
  val navigator = LocalShellNavigator.current
  val id = route.id
  val stack = route.from.destination
  DisposableEffect(viewModel, id) {
    viewModel.show(id)
    viewModel.pageShown(id)
    onDispose { viewModel.pageHidden(id) }
  }
  DisposableEffect(route) {
    onDispose {
      if (!navigator.showsAnywhere { it is CharacterRoute && it.id == id }) viewModel.on(PronounIntent.PageClosed(id))
    }
  }
  LaunchedEffect(viewModel) { viewModel.closeRequests.collect { navigator.closeWithoutAsking(stack, route) } }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val leaving = (state as? CharacterPageState.Shown)?.let { pronounsLeaveCopy(it.character.fields.name) }
  GuardUnsavedChanges(route, draft = id) {
    leaving?.takeIf { viewModel.losesPronounEditsOnLeave(id) }?.let { copy ->
      UnsavedPage(copy.title, copy.message, copy.quittingName, discard = { viewModel.on(PronounIntent.Discard(id)) })
    }
  }
  var exporting by rememberSaveable { mutableStateOf(false) }
  var enlarged by rememberSaveable { mutableStateOf(false) }
  var pendingFormat by rememberSaveable { mutableStateOf<CardFormat?>(null) }
  val saver = rememberFileSaver { target -> pendingFormat?.let { viewModel.export(it, target) } }
  val actions = PageActions(
    onBack = { navigator.pop(stack) },
    onRetry = viewModel::retry,
    onReloadUnreadPage = viewModel::reloadUnreadPage,
    onExport = { exporting = true },
    onDismissExportNote = viewModel::dismissExportNote,
    onAvatar = { enlarged = true },
    onDelete = { viewModel.deletion.ask(id) },
    onPronoun = { form, text -> viewModel.on(PronounIntent.Set(form, text)) },
    onSavePronouns = { viewModel.on(PronounIntent.Save) },
  )
  CharacterContent(state, actions, modifier, route.from)
  val shown = state
  if (shown is CharacterPageState.Deletable && shown.delete.asking) {
    val deletion = viewModel.deletion
    val deleteActions = DeleteActions(deletion::pick, { deletion.confirm(shown.subject.id, it) }, deletion::cancel)
    DeleteSheet(shown.subject, shown.delete, deleteActions)
  }
  if (shown !is CharacterPageState.Shown) return
  val character = shown.character
  if (exporting) {
    ExportSheet(character, onChoose = { format ->
      exporting = false
      pendingFormat = format
      saver.choose(proposedFileName(character.fields.name, format.savedFileType), format.savedFileType)
    }, onDismiss = { exporting = false })
  }
  val path = shown.avatarPath
  if (enlarged && path != null) FullScreenAvatar(character.fields.name, path) { enlarged = false }
}

@Composable
internal fun CharacterContent(
  state: CharacterPageState,
  actions: PageActions,
  modifier: Modifier = Modifier,
  from: CharacterPageFrom = CharacterPageFrom.Library,
) {
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(GlorianaTheme.gutter)) {
    if (!onWorkbench || from == CharacterPageFrom.Chat) {
      BackButton(stringResource(from.backLabel), actions.onBack)
    }
    when (state) {
      CharacterPageState.Loading -> Skeleton { PageSkeleton() }
      is CharacterPageState.CouldNotLoad -> UnreadPageNote(state, actions)
      CharacterPageState.Gone -> Unit
      is CharacterPageState.Shown -> ShownPage(state, actions)
    }
  }
}

@Composable
private fun UnreadPageNote(state: CharacterPageState.CouldNotLoad, actions: PageActions) {
  val (headline, detail) = when (state.delete.progress) {
    DeleteProgress.Failed -> Res.string.delete_unread_failed to Res.string.delete_unread_failed_detail
    DeleteProgress.Idle, DeleteProgress.Confirming, DeleteProgress.Deleting ->
      Res.string.page_error to Res.string.page_error_detail
  }
  val delete = NoteAction(
    stringResource(Res.string.delete),
    actions.onDelete,
    icon = Res.drawable.ic_delete,
    spokenLabel = stringResource(Res.string.delete_this_character),
  )
  RetryNote(stringResource(headline), detail, actions.onReloadUnreadPage, otherAction = delete)
}

@Composable
private fun ShownPage(state: CharacterPageState.Shown, actions: PageActions) {
  val spacing = GlorianaTheme.spacing
  val character = state.character
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
    Header(character, state.avatarPath, state.export is ExportState.Running, actions)
    exportNote(state.export)?.let { note ->
      NoteCard(onDismiss = actions.onDismissExportNote) {
        NoteLine(note)
        GlorianaButton(stringResource(Res.string.export_again), actions.onExport, icon = Res.drawable.ic_file_save_20)
      }
    }
    if (state.delete.progress == DeleteProgress.Failed) NotDeletedNote(character.fields.name, actions.onDelete)
    ActionsRow(character.id, state.export, actions)
    val pronouns = PronounEditing(state.shownPronouns, state.pronouns, actions.onPronoun, actions.onSavePronouns)
    CharacterPanels(character, pronouns, actions.onRetry)
  }
}

private class PronounsLeaveCopy(val title: String, val message: String, val quittingName: String)

@Composable
private fun pronounsLeaveCopy(name: String): PronounsLeaveCopy {
  val pronounsOf = stringResource(Res.string.pronouns_of, name)
  return PronounsLeaveCopy(
    title = stringResource(Res.string.discard_title),
    message = stringResource(Res.string.changes_not_saved, pronounsOf),
    quittingName = pronounsOf,
  )
}

@Composable
private fun Header(character: Character, avatarPath: String?, exporting: Boolean, actions: PageActions) {
  val spacing = GlorianaTheme.spacing
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.panel
  var menu by rememberSaveable { mutableStateOf(false) }
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s14)) {
    val avatarLabel = stringResource(Res.string.avatar_full_screen, character.fields.name)
    val opens = if (avatarPath != null) {
      Modifier.tappable(shape, Role.Image, avatarLabel, onClick = actions.onAvatar)
    } else {
      Modifier
    }
    val avatarModifier = Modifier.size(HeaderAvatar).clip(shape).then(opens)
    CharacterPicture(character.id, character.fields.name, avatarPath, avatarModifier)
    Column(Modifier.weight(1f)) {
      Text(character.fields.name, style = GlorianaTheme.type.material.headlineLarge, color = colors.text)
      metaLine(character.fields.creator, character.fields.characterVersion)?.let {
        Text(it, style = GlorianaTheme.type.material.bodyMedium, color = colors.textMuted)
      }
    }
    val notYet = stringResource(Res.string.not_available_yet)
    val edit = stringResource(Res.string.edit)
    GlorianaIconButton(Res.drawable.ic_edit, edit, {}, enabled = false, stateDescription = notYet)
    Box {
      GlorianaIconButton(Res.drawable.ic_more_horiz, stringResource(Res.string.more), { menu = true })
      DropdownMenu(menu, { menu = false }, containerColor = colors.raised) {
        DropdownMenuItem(
          text = { Text(stringResource(Res.string.delete)) },
          onClick = {
            menu = false
            actions.onDelete()
          },
          leadingIcon = { Icon(painterResource(Res.drawable.ic_delete), null) },
          enabled = !exporting,
        )
      }
    }
  }
}

@Composable
private fun ActionsRow(characterId: Uuid, export: ExportState?, actions: PageActions) {
  val spacing = GlorianaTheme.spacing
  val running = export as? ExportState.Running
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
      StartChatButton(characterId)
      GlorianaButton(
        stringResource(Res.string.export),
        actions.onExport,
        kind = ButtonKind.Secondary,
        icon = Res.drawable.ic_file_save_20,
        enabled = running == null,
      )
    }
    running?.let { RunningLine(stringResource(Res.string.exporting, it.fileName)) }
  }
}

@Composable
private fun PageSkeleton() {
  val spacing = GlorianaTheme.spacing
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s12)) {
      SkeletonBlock(Modifier.size(HeaderAvatar))
      Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
        SkeletonBlock(Modifier.size(width = SkeletonName, height = spacing.s20))
        SkeletonBlock(Modifier.size(width = SkeletonMeta, height = spacing.s12))
      }
    }
    SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonActions))
    SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonPanel), on = SkeletonSurface.Raised)
  }
}
