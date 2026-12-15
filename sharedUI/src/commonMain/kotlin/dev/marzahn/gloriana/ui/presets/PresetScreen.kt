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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.NotSavedCopy
import dev.marzahn.gloriana.ui.components.NotSavedNote
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PageName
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
import dev.marzahn.gloriana.ui.itempages.CloseSessionOffScreen
import dev.marzahn.gloriana.ui.itempages.CloseWhenGone
import dev.marzahn.gloriana.ui.itempages.GuardLeaving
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
import dev.marzahn.gloriana.ui.resources.ic_file_save_20
import dev.marzahn.gloriana.ui.resources.ic_view_list
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.preset_default_cant_delete
import dev.marzahn.gloriana.ui.resources.preset_error
import dev.marzahn.gloriana.ui.resources.preset_error_detail
import dev.marzahn.gloriana.ui.resources.preset_not_saved_detail
import dev.marzahn.gloriana.ui.resources.preset_not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.preset_refused_default
import dev.marzahn.gloriana.ui.resources.preset_refused_default_detail
import dev.marzahn.gloriana.ui.resources.save_changes_first
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun rememberPresetPage(part: PresetPart): PresetViewModel {
  val viewModel: PresetViewModel = koinViewModel()
  val sessions: PresetSessions = koinInject()
  LaunchedEffect(viewModel, part.presetId) { viewModel.show(part.presetId) }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val shown = state as? PresetPageState.Shown
  CloseWhenGone(part.from.destination, part, gone = state == PresetPageState.Gone || shown?.lacksPartOf(part) == true)
  if (part is PresetRoute) {
    val id = part.presetId
    CloseSessionOffScreen(part) { sessions.closed(id) }
    GuardLeaving(
      part,
      PageLeaving(
        copy = shown?.let { savedItemLeaveCopy(it.name) },
        losesEdits = { (viewModel.state.value as? PresetPageState.Shown)?.losesEditsOnLeave == true },
        discard = { sessions.discard(id) },
      ),
    )
  }
  return viewModel
}

private fun PresetPageState.Shown.lacksPartOf(part: PresetPart): Boolean =
  part is PresetEntryRoute && entry(part.entryId) == null

@Composable
fun PresetScreen(route: PresetRoute, modifier: Modifier = Modifier) {
  val viewModel = rememberPresetPage(route)
  val navigator = LocalShellNavigator.current
  val state by viewModel.state.collectAsStateWithLifecycle()
  var asking by rememberGroupPrompt()
  val exports: PresetExports = koinInject()
  DisposableEffect(exports, route) {
    exports.runs.pageShown(route.presetId)
    onDispose { exports.runs.pageHidden(route.presetId) }
  }
  val saver = rememberFileSaver { target -> viewModel.on(PresetIntent.Export(target)) }
  val shown = state as? PresetPageState.Shown
  val actions = PresetPageActions(
    onBack = { navigator.pop(route.from.destination) },
    onIntent = viewModel::on,
    onOpen = { navigator.push(it, route.from.destination) },
    onAddEntry = { viewModel.addEntry(route.from)?.let { navigator.push(it, route.from.destination) } },
    onExport = { shown?.let { saver.choose(proposedFileName(it.name, SavedFileType.Json), SavedFileType.Json) } },
  )
  PresetPageContent(state, actions, onAskGroup = { asking = it }, modifier, route.from)
  shown?.let { page ->
    PresetDeleteQuestion(
      page.session.work,
      page.name,
      onConfirm = { viewModel.on(PresetIntent.ConfirmDelete) },
      onDismiss = { viewModel.on(PresetIntent.CancelDelete) },
    )
    asking?.let { prompt ->
      GroupPromptSheet(prompt, page.content, onDone = { intent ->
        asking = null
        intent?.let(viewModel::on)
      })
    }
  }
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
      is PresetPageState.Shown -> ShownPage(state, actions, onAskGroup, viewport, from)
    }
  }
}

@Composable
private fun ShownPage(
  page: PresetPageState.Shown,
  actions: PresetPageActions,
  onAskGroup: (GroupPrompt) -> Unit,
  viewport: ScrollViewport,
  from: LibraryPageFrom,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val id = page.stored.id
  Column(modifier) {
    page.session.importNotes?.let { notes ->
      ImportNotesView(notes, page.name, { actions.onIntent(PresetIntent.DismissImportNotes) })
    }
    Header(page, actions)
    Box(Modifier.padding(bottom = spacing.s8)) { PresetSaveButton(page, actions.onIntent) }
    Outcome(page, actions)
    EntriesPanel(
      page.content.rows,
      EntriesActions(
        onIntent = actions.onIntent,
        onOpenEntry = { actions.onOpen(PresetEntryRoute(id, it, from)) },
        onAddEntry = actions.onAddEntry,
        onAskGroup = onAskGroup,
      ),
      viewport,
      Modifier.padding(top = spacing.s8),
    )
    WrappersPanel(page, { actions.onOpen(PresetWrapperRoute(id, it, from)) }, Modifier.padding(top = spacing.s24))
  }
}

@Composable
private fun Header(page: PresetPageState.Shown, actions: PresetPageActions) {
  val entries = page.content.entries
  DetailHeader(
    Res.drawable.ic_view_list,
    name = PageName.Named(page.name),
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

@Composable
private fun PresetMoreMenu(page: PresetPageState.Shown, actions: PresetPageActions) {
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
  GlorianaMoreMenu(stringResource(Res.string.more_for, page.name), items)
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
  NotSavedNote(failure, PresetSaveFailures, page.name, modifier.padding(bottom = GlorianaTheme.spacing.s8))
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
    ItemWorkNotes(
      page.session.work,
      page.name,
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
          GlorianaButton(stringResource(Res.string.export_again), actions.onExport, icon = Res.drawable.ic_file_save_20)
        }
      }
      null -> Unit
    }
  }
}
