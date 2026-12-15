package dev.marzahn.gloriana.ui.settings.tavo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.tavo.TavoItemFailure
import dev.marzahn.gloriana.logic.tavo.TavoItemKind
import dev.marzahn.gloriana.ui.files.rememberFilePicker
import dev.marzahn.gloriana.ui.importing.ImportKindRow
import dev.marzahn.gloriana.ui.importing.RunningImportCopy
import dev.marzahn.gloriana.ui.importing.RunningImportPage
import dev.marzahn.gloriana.ui.importing.WholeFailureImportPage
import dev.marzahn.gloriana.ui.importing.interruption
import dev.marzahn.gloriana.ui.library.AlreadyInLibrarySheet
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.ic_move_to_inbox_20
import dev.marzahn.gloriana.ui.resources.import_choose_another
import dev.marzahn.gloriana.ui.resources.tavo_import_items_progress
import dev.marzahn.gloriana.ui.resources.tavo_import_not_imported
import dev.marzahn.gloriana.ui.resources.tavo_import_page_running
import dev.marzahn.gloriana.ui.resources.tavo_import_panel_title
import dev.marzahn.gloriana.ui.resources.tavo_import_reading
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun TavoImportScreen(modifier: Modifier = Modifier) {
  val viewModel: TavoImportViewModel = koinViewModel()
  val state by viewModel.state.collectAsStateWithLifecycle()
  val navigator = LocalShellNavigator.current
  val picker = rememberFilePicker(TavoBackupFileChoice) { files ->
    files.firstOrNull()?.let(viewModel::start)
  }
  DisposableEffect(viewModel) {
    viewModel.onPageShown(true)
    onDispose { viewModel.onPageShown(false) }
  }
  TavoImportContent(
    state = state,
    onBack = { navigator.pop(Destination.Settings) },
    onPickFile = picker::pick,
    onAnswer = viewModel::answer,
    modifier = modifier,
  )
}

@Composable
internal fun TavoImportContent(
  state: TavoImportUiState,
  onBack: () -> Unit,
  onPickFile: () -> Unit,
  onAnswer: (AlreadyInLibraryAnswer) -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestOnBack by rememberUpdatedState(onBack)
  when (val importState = state.importState) {
    ImportTaskState.Idle -> LaunchedEffect(Unit) { latestOnBack() }
    is ImportTaskState.Running -> RunningTavoImport(importState, state.backgroundRefused, onBack, onAnswer, modifier)
    is ImportTaskState.Finished -> when (val outcome = importState.outcome) {
      is ImportOutcome.WithReport -> {
        val interruption = outcome.interruption(
          timeoutCount = { report -> report.failed.count { it.reason == TavoItemFailure.BackgroundTimeRanOut } },
          storageCount = { report -> report.failed.count { it.reason == TavoItemFailure.StorageFull } },
        )
        TavoImportResultContent(
          fileName = importState.sourceName,
          report = outcome.report,
          interruption = interruption,
          otherImportRunning = state.otherImportRunning,
          onBack = onBack,
          onPickAnother = onPickFile,
          modifier = modifier,
        )
      }
      is ImportOutcome.Failed -> {
        val copy = wholeFailureCopy(importState.sourceName, outcome.problem)
        WholeFailureImportPage(
          backLabel = stringResource(Res.string.destination_settings),
          title = stringResource(Res.string.tavo_import_not_imported),
          sourceName = importState.sourceName,
          headline = copy.headline,
          detail = copy.detail,
          buttonLabel = stringResource(Res.string.import_choose_another),
          otherImportRunning = state.otherImportRunning,
          onBack = onBack,
          onPickAnother = onPickFile,
          modifier = modifier,
        )
      }
    }
  }
}

@Composable
private fun RunningTavoImport(
  running: ImportTaskState.Running<Unit, TavoItemKind>,
  backgroundRefused: Boolean,
  onBack: () -> Unit,
  onAnswer: (AlreadyInLibraryAnswer) -> Unit,
  modifier: Modifier = Modifier,
) {
  val done = running.progress.done
  val total = running.progress.of
  val copy = RunningImportCopy(
    backLabel = stringResource(Res.string.destination_settings),
    title = stringResource(Res.string.tavo_import_page_running),
    sourceName = running.sourceName,
    readingText = stringResource(Res.string.tavo_import_reading),
    progressText = stringResource(Res.string.tavo_import_items_progress, done, total),
    panelIcon = Res.drawable.ic_move_to_inbox_20,
    panelTitle = stringResource(Res.string.tavo_import_panel_title),
  )
  val kinds = running.kinds.map { kind ->
    ImportKindRow(
      icon = kind.kind.icon,
      label = stringResource(kind.kind.label),
      done = kind.done,
      total = kind.total,
      active = kind.active,
      waitingForAnswer = kind.active && running.question != null,
    )
  }
  RunningImportPage(copy, backgroundRefused, running.reading, done, total, kinds, onBack, modifier)
  running.question?.let { question -> AlreadyInLibrarySheet(question, onAnswer) }
}
