package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.regexscripts.import.SkippedRegexZipEntry
import dev.marzahn.gloriana.ui.components.DefaultDeletion
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DetailSkeleton
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.InfoLine
import dev.marzahn.gloriana.ui.components.MutedLine
import dev.marzahn.gloriana.ui.components.deleteMenuItem
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.components.NotSavedCopy
import dev.marzahn.gloriana.ui.components.NotSavedNote
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.PinnedActions
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.SaveButton
import dev.marzahn.gloriana.ui.components.SkeletonHeader
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.FileChoice
import dev.marzahn.gloriana.ui.files.rememberFilePicker
import dev.marzahn.gloriana.ui.files.rememberFileSaver
import dev.marzahn.gloriana.ui.itempages.ItemPageEffects
import dev.marzahn.gloriana.ui.itempages.NewItemLeaveCopy
import dev.marzahn.gloriana.ui.itempages.NewItemMessage
import dev.marzahn.gloriana.ui.itempages.PageLeaving
import dev.marzahn.gloriana.ui.itempages.focusOnceWhenNew
import dev.marzahn.gloriana.ui.itempages.leaveCopy
import dev.marzahn.gloriana.ui.lists.ItemNotDeletedNote
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.discard_new_regex_set
import dev.marzahn.gloriana.ui.resources.discard_new_regex_set_unnamed
import dev.marzahn.gloriana.ui.resources.discard_regex_set_title
import dev.marzahn.gloriana.ui.resources.ic_find_replace
import dev.marzahn.gloriana.ui.resources.ic_info_20
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.new_regex_set
import dev.marzahn.gloriana.ui.resources.not_saved_detail
import dev.marzahn.gloriana.ui.resources.not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.quit_name_new_regex_set
import dev.marzahn.gloriana.ui.resources.regex_json_not_added
import dev.marzahn.gloriana.ui.resources.regex_json_not_added_detail
import dev.marzahn.gloriana.ui.resources.regex_set_error
import dev.marzahn.gloriana.ui.resources.regex_set_error_detail
import dev.marzahn.gloriana.ui.resources.regex_set_fix_replacement
import dev.marzahn.gloriana.ui.resources.regex_set_replacements_on
import dev.marzahn.gloriana.ui.resources.regex_zip_rest_imported
import dev.marzahn.gloriana.ui.resources.regex_zip_skipped_headline
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

internal val RegexJsonFileChoice = FileChoice.byExtension(listOf("json"), several = false)

private val RegexSetSaveFailures =
  NotSavedCopy.forANamedItem(Res.string.not_saved_storage_detail, Res.string.not_saved_detail)

private val NewRegexSetLeaveCopy = NewItemLeaveCopy(
  Res.string.discard_regex_set_title,
  NewItemMessage.ByName(Res.string.discard_new_regex_set_unnamed, Res.string.discard_new_regex_set),
  Res.string.quit_name_new_regex_set,
)

@Composable
internal fun rememberRegexSetPage(route: RegexSetPart): RegexSetViewModel {
  val viewModel: RegexSetViewModel = koinViewModel()
  val sessions: RegexSetSessions = koinInject()
  SideEffect(viewModel, route) { viewModel.show(route) }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val shown = state as? RegexSetPageState.Shown
  val leavingCopy = shown?.let { leaveCopy(it.savedName, it.draft.name, NewRegexSetLeaveCopy) }
  ItemPageEffects(
    destination = route.from.destination,
    route = route,
    shownRoute = shown?.route?.let(route::onPage),
    leaving = PageLeaving(
      copy = leavingCopy.takeIf { route is RegexSetPageRoute },
      losesEdits = { sessions.current(route.edited).losesEditsOnLeave },
      discard = { sessions.discard(route.edited) },
    ),
    onClose = { sessions.closed(route.edited) },
    gone = state == RegexSetPageState.Gone || shown?.lacksPartOf(route) == true,
  )
  return viewModel
}

private fun RegexSetPageState.Shown.lacksPartOf(route: RegexSetPart): Boolean =
  route is RegexReplacementRoute && draft.scripts.none { it.id == route.scriptId }

@Composable
internal fun RegexSetSaveButton(page: RegexSetPageState.Shown, onSave: () -> Unit) {
  SaveButton(page.session.isSaving, page.canSave, onSave)
}

@Composable
internal fun RegexSetSaveNote(page: RegexSetPageState.Shown) {
  page.session.notSaved?.let { failure -> NotSavedNote(failure, RegexSetSaveFailures, page.shownName) }
}

@Composable
fun RegexSetScreen(route: RegexSetPageRoute, modifier: Modifier = Modifier) {
  val viewModel = rememberRegexSetPage(route)
  val navigator = LocalShellNavigator.current
  val destination = route.from.destination
  val nameFocus = remember { FocusRequester() }
  LaunchedEffect(viewModel) {
    viewModel.saveRefused.collect { refusal ->
      when (refusal) {
        RegexSetSaveRefusal.NoSetName -> nameFocus.requestFocus()
        is RegexSetSaveRefusal.InvalidReplacement -> Unit
      }
    }
  }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val shown = state as? RegexSetPageState.Shown
  val exports: RegexSetExports = koinInject()
  DisposableEffect(exports, route) {
    exports.runs.pageShown(route.edited.id)
    onDispose { exports.runs.pageHidden(route.edited.id) }
  }
  val saver = rememberFileSaver { target -> viewModel.on(RegexSetIntent.ExportSet(target)) }
  val jsonPicker = rememberFilePicker(RegexJsonFileChoice) { files ->
    files.firstOrNull()?.let { viewModel.on(RegexSetIntent.AddFromJson(it)) }
  }
  val actions = RegexSetPageActions(
    onBack = { navigator.pop(destination) },
    onIntent = viewModel::on,
    onOpenReplacement = { scriptId ->
      shown?.let { navigator.push(it.route.replacementRoute(scriptId), destination) }
    },
    onAddReplacement = { viewModel.addReplacement()?.let { navigator.push(it, destination) } },
    onAddFromJson = jsonPicker::pick,
    onExport = { shown?.savedName?.let(saver::chooseZipFor) },
  )
  RegexSetPageContent(state, actions, modifier, route.from, nameFocus)
  shown?.stored?.let { stored ->
    RegexSetDeleteQuestion(
      shown.session.work,
      stored.name,
      stored.scripts.size,
      shown.chatCount,
      onConfirm = { viewModel.on(RegexSetIntent.ConfirmDelete) },
      onDismiss = { viewModel.on(RegexSetIntent.CancelDelete) },
    )
  }
}

class RegexSetPageActions(
  val onBack: () -> Unit = {},
  val onIntent: (RegexSetIntent) -> Unit = {},
  val onOpenReplacement: (Uuid) -> Unit = {},
  val onAddReplacement: () -> Unit = {},
  val onAddFromJson: () -> Unit = {},
  val onExport: () -> Unit = {},
)

@Composable
internal fun RegexSetPageContent(
  state: RegexSetPageState,
  actions: RegexSetPageActions,
  modifier: Modifier = Modifier,
  from: RegexSetPageFrom = (state as? RegexSetPageState.Shown)?.route?.from ?: RegexSetPageFrom.Library,
  nameFocus: FocusRequester = remember { FocusRequester() },
) {
  val shown = state as? RegexSetPageState.Shown
  DetailPage(
    back = PageBack(stringResource(from.backLabel), actions.onBack),
    modifier = modifier.focusOnceWhenNew(state.isNew, nameFocus),
    header = shown?.let { page -> { RegexSetHeader(page) } },
    headerActions = shown?.let { page ->
      {
        if (page.stored != null) {
          GlorianaMoreMenu(
            stringResource(Res.string.more_for, page.shownName),
            listOf(
              regexExportMenuItem(page.export, hasChanges = page.hasChanges, onExport = actions.onExport),
              deleteMenuItem(
                onClick = { actions.onIntent(RegexSetIntent.AskToDelete) },
                enabled = page.session.isIdle,
              ),
            ),
          )
        }
      }
    },
    pinnedActions = shown?.let { page ->
      PinnedActions(RegexSetNoticeKey.shownOn(page)) {
        RegexSetSaveButton(page) { actions.onIntent(RegexSetIntent.Save) }
      }
    },
  ) {
    when (state) {
      RegexSetPageState.Loading, RegexSetPageState.Gone -> DetailSkeleton(SkeletonHeader.Tile, buttons = 1)
      RegexSetPageState.CouldNotLoad -> RetryNote(
        stringResource(Res.string.regex_set_error),
        Res.string.regex_set_error_detail,
        onRetry = { actions.onIntent(RegexSetIntent.Retry) },
      )
      is RegexSetPageState.Shown -> {
        RegexSetNotes(state, actions)
        RegexSetPanels(
          state,
          RegexSetEditing(
            nameFocus = nameFocus,
            onIntent = actions.onIntent,
            onOpenReplacement = actions.onOpenReplacement,
            onAddReplacement = actions.onAddReplacement,
            onAddFromJson = actions.onAddFromJson,
          ),
        )
      }
    }
  }
}

private data class RegexSetNoticeKey(
  val notSaved: SaveFailure? = null,
  val invalidReplacement: Boolean = false,
  val notDeleted: NotDeleted? = null,
  val export: ExportState? = null,
  val skippedImportFiles: Boolean = false,
  val rejectedJsonFile: String? = null,
) {
  companion object {
    fun shownOn(page: RegexSetPageState.Shown): RegexSetNoticeKey? = RegexSetNoticeKey(
      page.session.notSaved,
      page.session.invalidReplacement,
      page.session.work.notDeleted,
      page.export,
      page.session.skippedImportFiles.isNotEmpty(),
      page.session.rejectedJsonFile,
    ).takeUnless { it == RegexSetNoticeKey() }
  }
}

@Composable
private fun RegexSetHeader(page: RegexSetPageState.Shown) {
  val isNew = page.stored == null
  val title = page.draft.name.trim()
  val shared = (page.route as? RegexSetRoute)?.takeIf { it.from == RegexSetPageFrom.Library }
    ?.let { SharedItem.regexSet(it.id) }
  DetailHeader(
    icon = Res.drawable.ic_find_replace,
    name = PageName.of(title, stringResource(Res.string.new_regex_set)),
    shared = shared,
    meta = {
      val metaText = if (isNew) {
        stringResource(Res.string.not_saved_yet)
      } else {
        pluralStringResource(
          Res.plurals.regex_set_replacements_on,
          page.draft.scripts.size,
          page.draft.scripts.size,
          page.draft.scriptsOn,
        )
      }
      Text(metaText, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
    },
  )
}

@Composable
private fun RegexSetNotes(page: RegexSetPageState.Shown, actions: RegexSetPageActions) {
  RegexSetSaveNote(page)
  if (page.session.invalidReplacement) {
    NoteCard { NoteLine(AnnotatedString(stringResource(Res.string.regex_set_fix_replacement))) }
  }
  page.stored?.let { stored ->
    ItemNotDeletedNote(
      page.session.work,
      stored.name,
      DefaultDeletion.Allowed,
      onAskToDelete = { actions.onIntent(RegexSetIntent.AskToDelete) },
    )
  }
  RegexSetExportNote(
    page.export,
    onExportAgain = actions.onExport,
    onDismiss = { actions.onIntent(RegexSetIntent.DismissExportNote) },
  )
  if (page.session.skippedImportFiles.isNotEmpty()) {
    SkippedImportFilesNote(
      skippedFiles = page.session.skippedImportFiles,
      onDismiss = { actions.onIntent(RegexSetIntent.DismissSkippedImport) },
    )
  }
  page.session.rejectedJsonFile?.let { fileName ->
    RejectedJsonFileNote(
      fileName = fileName,
      onDismiss = { actions.onIntent(RegexSetIntent.DismissRejectedJson) },
    )
  }
}

@Composable
private fun SkippedImportFilesNote(skippedFiles: List<SkippedRegexZipEntry>, onDismiss: () -> Unit) {
  val count = skippedFiles.size
  val headline = pluralStringResource(Res.plurals.regex_zip_skipped_headline, count, count)
  val lines = skippedFileLines(skippedFiles) + stringResource(Res.string.regex_zip_rest_imported)
  InfoCard(Res.drawable.ic_info_20, onDismiss = onDismiss) {
    InfoLine(AnnotatedString(headline), detail = null)
    lines.forEach { MutedLine(it) }
  }
}

@Composable
private fun RejectedJsonFileNote(fileName: String, onDismiss: () -> Unit) {
  NoteCard(onDismiss = onDismiss) {
    NoteLine(
      boldThenPlain(
        stringResource(Res.string.regex_json_not_added, fileName),
        stringResource(Res.string.regex_json_not_added_detail),
      ),
    )
  }
}
