package dev.marzahn.gloriana.ui.presets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.NotSavedCopy
import dev.marzahn.gloriana.ui.components.NotSavedNote
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.RefusedAsDefaultCopy
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.components.SaveButton
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SavedFileType
import dev.marzahn.gloriana.ui.files.exportNote
import dev.marzahn.gloriana.ui.files.proposedFileName
import dev.marzahn.gloriana.ui.files.rememberFileSaver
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
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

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
  LaunchedEffect(viewModel, part) { viewModel.show(part) }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val shown = state as? PresetPageState.Shown
  if (part !is PresetPageRoute) {
    LaunchedEffect(shown?.session?.nameFocus) {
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
      losesEdits = { (viewModel.state.value as? PresetPageState.Shown)?.losesEditsOnLeave == true },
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
  var asking by rememberGroupPrompt()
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
  )
  PresetPageContent(state, actions, onAskGroup = { asking = it }, modifier, route.from)
  if (shown is PresetPageState.Shown.Stored) {
    StoredPresetEffects(shown, viewModel::on)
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
internal fun PresetPageContent(
  state: PresetPageState,
  actions: PresetPageActions,
  onAskGroup: (GroupPrompt) -> Unit,
  modifier: Modifier = Modifier,
  from: LibraryPageFrom = LibraryPageFrom.Library,
) {
  val viewport = rememberScrollViewport()
  DetailPage(from.back(Res.string.back_to_presets, actions.onBack), modifier, viewport) {
    when (state) {
      PresetPageState.Loading, PresetPageState.Gone -> DetailSkeleton(SkeletonHeader.Tile, buttons = 1)
      PresetPageState.CouldNotLoad ->
        RetryNote(stringResource(Res.string.preset_error), Res.string.preset_error_detail) {
          actions.onIntent(PresetIntent.Retry)
        }
      is PresetPageState.Shown -> ShownPage(state, actions, onAskGroup, viewport)
    }
  }
}

@Composable
private fun ShownPage(
  page: PresetPageState.Shown,
  actions: PresetPageActions,
  onAskGroup: (GroupPrompt) -> Unit,
  viewport: ScrollViewport,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val nameFocus = remember { FocusRequester() }
  val focusRequest = page.session.nameFocus
  LaunchedEffect(focusRequest) {
    if (focusRequest != null) {
      nameFocus.requestFocus()
      actions.onIntent(PresetIntent.NameFocused)
    }
  }
  val nameError = if (page.session.nameMissing) stringResource(Res.string.preset_no_name) else null
  Column(modifier) {
    if (page is PresetPageState.Shown.Stored) {
      page.session.importNotes?.let { notes ->
        ImportNotesView(notes, page.stored.name, { actions.onIntent(PresetIntent.DismissImportNotes) })
      }
    }
    Header(page, actions)
    Box(Modifier.padding(bottom = spacing.s8)) { PresetSaveButton(page, actions.onIntent) }
    Outcome(page, actions)
    Panel(
      Res.drawable.ic_tune,
      stringResource(Res.string.preset_panel),
      listOf {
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
      Modifier.padding(top = spacing.s8),
    )
    EntriesPanel(
      page.content.rows,
      EntriesActions(
        onIntent = actions.onIntent,
        onOpenEntry = { actions.onOpen(page.route.entryRoute(it)) },
        onAddEntry = actions.onAddEntry,
        onAskGroup = onAskGroup,
      ),
      viewport,
      Modifier.padding(top = spacing.s24),
    )
    WrappersPanel(page, { actions.onOpen(page.route.wrapperRoute(it)) }, Modifier.padding(top = spacing.s24))
  }
}

@Composable
private fun Header(page: PresetPageState.Shown, actions: PresetPageActions) {
  val name = PageName.of(page.preset.name.trim(), page.displayName())
  when (page) {
    is PresetPageState.Shown.New -> DetailHeader(
      Res.drawable.ic_view_list,
      name = name,
      modifier = Modifier.padding(bottom = GlorianaTheme.spacing.s16),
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
        modifier = Modifier.padding(bottom = GlorianaTheme.spacing.s16),
        shared = SharedItem.preset(page.stored.id),
        meta = {
          Text(
            entriesLine(entries.size, entries.count { it.enabled }),
            style = GlorianaTheme.type.material.bodyMedium,
            color = GlorianaTheme.colors.textMuted,
          )
          DefaultMark(page.isDefault)
        },
        actions = { PresetMoreMenu(page, actions) },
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
internal fun PresetSaveButton(
  page: PresetPageState.Shown,
  onIntent: (PresetIntent) -> Unit,
  beforeSave: () -> Boolean = { true },
) {
  SaveButton(page.unsaved.isSaving, page.canSave, { if (beforeSave()) onIntent(PresetIntent.Save) })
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
