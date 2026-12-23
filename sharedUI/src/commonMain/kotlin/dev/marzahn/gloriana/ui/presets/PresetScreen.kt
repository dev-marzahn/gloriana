package dev.marzahn.gloriana.ui.presets

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.KnownTags
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.components.NotSavedCopy
import dev.marzahn.gloriana.ui.components.NotSavedNote
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.PinnedActions
import dev.marzahn.gloriana.ui.components.RefusedAsDefaultCopy
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.components.SaveButton
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.components.TagsField
import dev.marzahn.gloriana.ui.components.onceLaidOut
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SavedFileType
import dev.marzahn.gloriana.ui.files.exportNote
import dev.marzahn.gloriana.ui.files.proposedFileName
import dev.marzahn.gloriana.ui.files.rememberFileSaver
import dev.marzahn.gloriana.ui.folders.FolderMoveItem
import dev.marzahn.gloriana.ui.folders.ItemFolderMoveOverlays
import dev.marzahn.gloriana.ui.itempages.ItemPageEffects
import dev.marzahn.gloriana.ui.itempages.PageLeaving
import dev.marzahn.gloriana.ui.itempages.savedItemLeaveCopy
import dev.marzahn.gloriana.ui.lists.ItemWorkNotes
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lists.rememberScrollViewport
import dev.marzahn.gloriana.ui.lists.deleteMenuItem
import dev.marzahn.gloriana.ui.lists.makeDefaultMenuItem
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_presets
import dev.marzahn.gloriana.ui.resources.export
import dev.marzahn.gloriana.ui.resources.export_again
import dev.marzahn.gloriana.ui.resources.exporting
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.field_tags
import dev.marzahn.gloriana.ui.resources.folder_move_to
import dev.marzahn.gloriana.ui.resources.ic_drive_file_move
import dev.marzahn.gloriana.ui.resources.ic_file_save_20
import dev.marzahn.gloriana.ui.resources.ic_tune
import dev.marzahn.gloriana.ui.resources.ic_view_list
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.new_preset
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.preset_default_cant_delete
import dev.marzahn.gloriana.ui.resources.preset_error
import dev.marzahn.gloriana.ui.resources.preset_error_detail
import dev.marzahn.gloriana.ui.resources.preset_name_hint
import dev.marzahn.gloriana.ui.resources.preset_no_name
import dev.marzahn.gloriana.ui.resources.preset_not_saved_detail
import dev.marzahn.gloriana.ui.resources.preset_not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.preset_panel
import dev.marzahn.gloriana.ui.resources.preset_refused_default
import dev.marzahn.gloriana.ui.resources.preset_refused_default_detail
import dev.marzahn.gloriana.ui.resources.save_changes_first
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private class PresetPageActions(
  val onBack: () -> Unit,
  val onIntent: (PresetIntent) -> Unit,
  val onOpen: (PresetPart) -> Unit,
  val onAddEntry: () -> Unit,
  val onExport: () -> Unit,
  val onMoveToFolder: () -> Unit,
)

@Composable
internal fun PresetPageState.Shown.displayName(): String = preset.name.trim().ifEmpty {
  when (this) {
    is PresetPageState.Shown.New -> stringResource(Res.string.new_preset)
    is PresetPageState.Shown.Stored -> stored.name
  }
}

@Composable
internal fun rememberPresetPage(part: PresetPart): PresetViewModel {
  val viewModel: PresetViewModel = koinViewModel()
  val sessions: PresetSessions = koinInject()
  val navigator = LocalShellNavigator.current
  SideEffect(viewModel, part) { viewModel.show(part) }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val shown = state as? PresetPageState.Shown
  if (part !is PresetPageRoute) {
    SideEffect(shown?.session?.nameFocus) {
      if (shown?.session?.nameFocus == NameFocusRequest.Focus) navigator.pop(part.from.destination)
    }
  }
  val leavingCopy = shown?.let { savedItemLeaveCopy(it.displayName()) }
  ItemPageEffects(
    destination = part.from.destination,
    route = part,
    shownRoute = shown?.route?.let(part::onPage),
    leaving = PageLeaving(
      copy = leavingCopy.takeIf { part is PresetPageRoute },
      losesEdits = { sessions.current(part.edited).losesEditsOnLeave },
      discard = { sessions.discard(part.edited) },
    ),
    onClose = { sessions.closed(part.edited) },
    gone = state == PresetPageState.Gone ||
      (shown != null && part is PresetEntryRoute && shown.entry(part.entryId) == null),
  )
  return viewModel
}

@Composable
fun PresetScreen(route: PresetPageRoute, modifier: Modifier = Modifier) {
  val viewModel = rememberPresetPage(route)
  val navigator = LocalShellNavigator.current
  val state by viewModel.state.collectAsStateWithLifecycle()
  val knownTags by viewModel.knownTags.collectAsStateWithLifecycle()
  val currentFolderId by viewModel.currentFolderId.collectAsStateWithLifecycle()
  val currentFolderName by viewModel.currentFolderName.collectAsStateWithLifecycle()
  var asking by rememberGroupPrompt()
  var movingToFolder by rememberSaveable { mutableStateOf(false) }
  val saver = rememberFileSaver { target -> viewModel.on(PresetIntent.Export(target)) }
  val shown = state as? PresetPageState.Shown
  val actions = PresetPageActions(
    onBack = { navigator.pop(route.from.destination) },
    onIntent = viewModel::on,
    onOpen = { navigator.push(it, route.from.destination) },
    onAddEntry = { viewModel.addEntry()?.let { navigator.push(it, route.from.destination) } },
    onExport = {
      if (shown is PresetPageState.Shown.Stored) {
        saver.choose(proposedFileName(shown.stored.name, SavedFileType.Json), SavedFileType.Json)
      }
    },
    onMoveToFolder = { movingToFolder = true },
  )
  PresetPageContent(state, actions, onAskGroup = { asking = it }, modifier, route.from, currentFolderName, knownTags)
  if (shown is PresetPageState.Shown.Stored) {
    StoredPresetEffects(shown, viewModel::on)
    ItemFolderMoveOverlays(
      item = FolderMoveItem(shown.stored.id, shown.stored.name),
      currentFolderId = currentFolderId,
      mover = viewModel.folders,
      movingToFolder = movingToFolder,
      onDismissMove = { movingToFolder = false },
    )
  }
  shown?.let { page ->
    asking?.let { prompt ->
      GroupPromptSheet(prompt, page.content, onDone = { intent ->
        asking = null
        intent?.let(viewModel::on)
      })
    }
  }
}

@Composable
private fun StoredPresetEffects(page: PresetPageState.Shown.Stored, onIntent: (PresetIntent) -> Unit) {
  val exports: PresetExports = koinInject()
  val stored = page.stored
  DisposableEffect(exports, stored.id) {
    exports.runs.pageShown(stored.id)
    onDispose { exports.runs.pageHidden(stored.id) }
  }
  PresetDeleteQuestion(
    page.session.work,
    stored.name,
    onConfirm = { onIntent(PresetIntent.ConfirmDelete) },
    onDismiss = { onIntent(PresetIntent.CancelDelete) },
  )
}

@Composable
private fun PresetPageContent(
  state: PresetPageState,
  actions: PresetPageActions,
  onAskGroup: (GroupPrompt) -> Unit,
  modifier: Modifier = Modifier,
  from: LibraryPageFrom = LibraryPageFrom.Library,
  folderName: String? = null,
  knownTags: KnownTags = KnownTags.Loading,
) {
  val viewport = rememberScrollViewport()
  val back = if (from == LibraryPageFrom.Library && folderName != null) {
    PageBack(folderName, actions.onBack)
  } else {
    from.back(Res.string.back_to_presets, actions.onBack)
  }
  val shown = state as? PresetPageState.Shown
  DetailPage(
    back = back,
    modifier = modifier,
    viewport = viewport,
    header = shown?.let { page ->
      {
        (page as? PresetPageState.Shown.Stored)?.session?.importNotes?.let { notes ->
          ImportNotesView(notes, page.stored.name, { actions.onIntent(PresetIntent.DismissImportNotes) })
        }
        Header(page)
      }
    },
    headerActions = shown?.let { page ->
      { if (page is PresetPageState.Shown.Stored) PresetMoreMenu(page, actions) }
    },
    pinnedActions = shown?.let { page ->
      PinnedActions(PresetNoticeKey.shownOn(page)) {
        PresetSaveRow(page, actions.onIntent)
      }
    },
  ) {
    when (state) {
      PresetPageState.Loading, PresetPageState.Gone -> DetailSkeleton(SkeletonHeader.Tile, buttons = 1)
      PresetPageState.CouldNotLoad ->
        RetryNote(stringResource(Res.string.preset_error), Res.string.preset_error_detail) {
          actions.onIntent(PresetIntent.Retry)
        }
      is PresetPageState.Shown -> ShownPage(state, actions, onAskGroup, viewport, knownTags)
    }
  }
}

private data class PresetNoticeKey(
  val notSaved: SaveFailure? = null,
  val notDeleted: NotDeleted? = null,
  val notMadeDefault: Boolean = false,
  val export: ExportState? = null,
) {
  companion object {
    fun shownOn(page: PresetPageState.Shown): PresetNoticeKey? = PresetNoticeKey(
      page.session.notSaved,
      page.session.work.notDeleted,
      page.session.work.notMadeDefault,
      (page as? PresetPageState.Shown.Stored)?.export,
    ).takeUnless { it == PresetNoticeKey() }
  }
}

@Composable
private fun ShownPage(
  page: PresetPageState.Shown,
  actions: PresetPageActions,
  onAskGroup: (GroupPrompt) -> Unit,
  viewport: ScrollViewport,
  knownTags: KnownTags,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val nameFocus = remember { FocusRequester() }
  val focusRequest = page.session.nameFocus
  val focusNameWhenAsked = modifier.onceLaidOut(focusRequest) {
    if (focusRequest != null) {
      nameFocus.requestFocus()
      actions.onIntent(PresetIntent.NameFocused)
    }
  }
  val nameError = if (page.session.nameMissing) stringResource(Res.string.preset_no_name) else null
  Column(focusNameWhenAsked) {
    Outcome(page, actions)
    Panel(
      Res.drawable.ic_tune,
      stringResource(Res.string.preset_panel),
      listOf(
        {
          LabelledField(
            stringResource(Res.string.field_name),
            hint = AnnotatedString(stringResource(Res.string.preset_name_hint)),
            error = nameError,
          ) {
            GlorianaTextField(
              page.preset.name,
              { actions.onIntent(PresetIntent.SetName(it)) },
              Modifier.fillMaxWidth().focusRequester(nameFocus),
              enabled = !page.unsaved.isSaving,
              error = nameError,
              selectAll = focusRequest == NameFocusRequest.SelectAll,
            )
          }
        },
        {
          TagsField(
            label = stringResource(Res.string.field_tags),
            tags = page.preset.tags,
            knownTags = knownTags,
            onChange = { actions.onIntent(PresetIntent.ChangeTags(it)) },
            enabled = !page.unsaved.isSaving,
          )
        },
      ),
    )
    val entryActions = EntriesActions(
      actions.onIntent,
      { actions.onOpen(page.route.entryRoute(it)) },
      actions.onAddEntry,
      onAskGroup,
    )
    EntriesPanel(page.content.rows, entryActions, viewport, Modifier.padding(top = spacing.s24))
    WrappersPanel(page, { actions.onOpen(page.route.wrapperRoute(it)) }, Modifier.padding(top = spacing.s24))
  }
}

@Composable
private fun Header(page: PresetPageState.Shown) {
  val name = PageName.of(page.preset.name.trim(), page.displayName())
  when (page) {
    is PresetPageState.Shown.New -> DetailHeader(
      Res.drawable.ic_view_list,
      name = name,
      meta = {
        Text(
          stringResource(Res.string.not_saved_yet),
          style = GlorianaTheme.type.material.bodyMedium,
          color = GlorianaTheme.colors.textMuted,
        )
      },
    )
    is PresetPageState.Shown.Stored -> {
      val entries = page.content.entries
      DetailHeader(
        Res.drawable.ic_view_list,
        name = name,
        shared = SharedItem.preset(page.stored.id),
        meta = {
          Text(
            entriesLine(entries.size, entries.count { it.enabled }),
            style = GlorianaTheme.type.material.bodyMedium,
            color = GlorianaTheme.colors.textMuted,
          )
          DefaultMark(page.showDefaultMark)
        },
      )
    }
  }
}

@Composable
private fun PresetMoreMenu(page: PresetPageState.Shown.Stored, actions: PresetPageActions) {
  val exporting = page.export is ExportState.Running
  val items = listOfNotNull(
    makeDefaultMenuItem(page.isDefault) { actions.onIntent(PresetIntent.MakeDefault) },
    MenuItem(
      stringResource(Res.string.folder_move_to),
      Res.drawable.ic_drive_file_move,
      onClick = actions.onMoveToFolder,
    ),
    MenuItem(
      stringResource(Res.string.export),
      Res.drawable.ic_file_save_20,
      onClick = actions.onExport,
      enabled = !page.hasChanges && !exporting,
      detail = if (page.hasChanges) stringResource(Res.string.save_changes_first) else null,
    ),
    deleteMenuItem(PresetDeletion, page.isDefault) { actions.onIntent(PresetIntent.AskToDelete) },
  )
  GlorianaMoreMenu(stringResource(Res.string.more_for, page.displayName()), items)
}

@Composable
internal fun PresetSaveRow(
  page: PresetPageState.Shown,
  onIntent: (PresetIntent) -> Unit,
  modifier: Modifier = Modifier,
  beforeSave: () -> Boolean = { true },
) {
  SaveButton(
    page.unsaved.isSaving,
    page.canSave,
    { if (beforeSave()) onIntent(PresetIntent.Save) },
    modifier,
  )
}

@Composable
internal fun SaveNote(page: PresetPageState.Shown, modifier: Modifier = Modifier) {
  val failure = page.session.notSaved ?: return
  NotSavedNote(failure, PresetSaveFailures, page.displayName(), modifier.padding(bottom = GlorianaTheme.spacing.s8))
}

internal val PresetDeletion = DefaultDeletion.Refused(
  Res.string.preset_default_cant_delete,
  RefusedAsDefaultCopy(Res.string.preset_refused_default, Res.string.preset_refused_default_detail),
)

private val PresetSaveFailures =
  NotSavedCopy.forANamedItem(Res.string.preset_not_saved_storage_detail, Res.string.preset_not_saved_detail)

@Composable
private fun Outcome(page: PresetPageState.Shown, actions: PresetPageActions) {
  val spacing = GlorianaTheme.spacing
  Column(Modifier.fillMaxWidth()) {
    SaveNote(page)
    if (page is PresetPageState.Shown.Stored) {
      ItemWorkNotes(
        page.session.work,
        page.stored.name,
        PresetDeletion,
        onMakeDefault = { actions.onIntent(PresetIntent.MakeDefault) },
        onAskToDelete = { actions.onIntent(PresetIntent.AskToDelete) },
        modifier = Modifier.padding(bottom = spacing.s8),
      )
      when (val export = page.export) {
        is ExportState.Running ->
          RunningLine(stringResource(Res.string.exporting, export.fileName), Modifier.padding(bottom = spacing.s8))
        is ExportState.NotSaved -> exportNote(export)?.let { note ->
          val dismiss = { actions.onIntent(PresetIntent.DismissExportNote) }
          NoteCard(Modifier.padding(bottom = spacing.s8), onDismiss = dismiss) {
            NoteLine(note)
            GlorianaButton(
              stringResource(Res.string.export_again),
              actions.onExport,
              icon = Res.drawable.ic_file_save_20,
            )
          }
        }
        null -> Unit
      }
    }
  }
}
