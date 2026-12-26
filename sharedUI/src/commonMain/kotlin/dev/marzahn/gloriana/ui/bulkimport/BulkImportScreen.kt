package dev.marzahn.gloriana.ui.bulkimport

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportProblem
import dev.marzahn.gloriana.logic.bulkimport.BulkImportReport
import dev.marzahn.gloriana.logic.bulkimport.BulkItemKind
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceKind
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.files.FilePickerFactory
import dev.marzahn.gloriana.ui.files.FolderPickerFactory
import dev.marzahn.gloriana.ui.importing.ImportAnotherAction
import dev.marzahn.gloriana.ui.importing.ImportInterruption
import dev.marzahn.gloriana.ui.importing.ImportResultCounts
import dev.marzahn.gloriana.ui.importing.ImportResultStrings
import dev.marzahn.gloriana.ui.importing.ImportResultView
import dev.marzahn.gloriana.ui.importing.RunningImportCopy
import dev.marzahn.gloriana.ui.importing.RunningImportView
import dev.marzahn.gloriana.ui.importing.WholeFailureImportPage
import dev.marzahn.gloriana.ui.importing.interruption
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.detailPage
import dev.marzahn.gloriana.ui.presets.SamplerOfferSheet
import dev.marzahn.gloriana.ui.presets.text
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.bulk_count_files_failed
import dev.marzahn.gloriana.ui.resources.bulk_import_done
import dev.marzahn.gloriana.ui.resources.bulk_import_done_none
import dev.marzahn.gloriana.ui.resources.bulk_import_done_with_failures
import dev.marzahn.gloriana.ui.resources.bulk_import_files_progress
import dev.marzahn.gloriana.ui.resources.bulk_import_not_imported
import dev.marzahn.gloriana.ui.resources.bulk_import_reading
import dev.marzahn.gloriana.ui.resources.bulk_storage_ran_out_detail
import dev.marzahn.gloriana.ui.resources.bulk_storage_ran_out_headline
import dev.marzahn.gloriana.ui.resources.bulk_timeout_detail
import dev.marzahn.gloriana.ui.resources.bulk_timeout_headline
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun BulkImportScreen(route: BulkImportRoute, modifier: Modifier = Modifier) {
  val viewModel: BulkImportViewModel = koinViewModel()
  val originState = remember(viewModel, route.origin) { viewModel.originState(route.origin) }
  val state by originState.state.collectAsStateWithLifecycle(initialValue = originState.initial)
  val navigator = LocalShellNavigator.current
  val folderPickerFactory: FolderPickerFactory = koinInject()
  val filePickerFactory: FilePickerFactory = koinInject()
  val folderPicker = folderPickerFactory.rememberPicker { folder ->
    viewModel.startFolder(folder, route.origin)
  }
  val sillyTavernPicker = folderPickerFactory.rememberPicker { folder ->
    viewModel.startSillyTavernFolder(folder, route.origin)
  }
  val zipPicker = filePickerFactory.rememberPicker(BulkZipFileChoice) { files ->
    files.firstOrNull()?.let { viewModel.startZip(it, route.origin) }
  }
  val destination = when (route.origin) {
    BulkImportOrigin.Library -> Destination.Library
    BulkImportOrigin.Settings -> Destination.Settings
  }
  if (navigator.current == destination && navigator.detailPage(destination) == route) {
    DisposableEffect(viewModel) {
      viewModel.onPageShown(true)
      onDispose { viewModel.onPageShown(false) }
    }
    val result = state.importState
    if (result is ImportTaskState.Finished && state.samplers.active == null) {
      LaunchedEffect(result) { viewModel.onResultShown(result) }
    }
  }
  val actions = BulkImportActions(
    onBack = { navigator.pop(destination) },
    onPickFolder = folderPicker::pick,
    onPickSillyTavernFolder = sillyTavernPicker::pick,
    onPickZip = zipPicker::pick,
    onAnswer = viewModel::answer,
    samplers = BulkSamplerActions(
      onPick = viewModel::pickOfferChoice,
      onCopy = viewModel::copyOffer,
      onDecline = viewModel::declineOffer,
      onSkipRest = viewModel::skipRemainingOffers,
    ),
  )
  BulkImportContent(route.origin, state, actions, modifier)
}

@Composable
internal fun BulkImportContent(
  origin: BulkImportOrigin,
  state: BulkImportUiState,
  actions: BulkImportActions,
  modifier: Modifier = Modifier,
) {
  val backLabel = when (origin) {
    BulkImportOrigin.Library -> stringResource(Res.string.destination_library)
    BulkImportOrigin.Settings -> stringResource(Res.string.destination_settings)
  }
  val latestOnBack by rememberUpdatedState(actions.onBack)
  when (val importState = state.importState) {
    ImportTaskState.Idle -> SideEffect(Unit) { latestOnBack() }
    is ImportTaskState.Running -> RunningBulkImport(
      backLabel = backLabel,
      running = importState,
      backgroundRefused = state.backgroundRefused,
      actions = actions,
      modifier = modifier,
    )
    is ImportTaskState.Finished -> FinishedBulkImport(
      backLabel = backLabel,
      finished = importState,
      state = state,
      actions = actions,
      modifier = modifier,
    )
  }
}

@Composable
private fun RunningBulkImport(
  backLabel: String,
  running: ImportTaskState.Running<BulkSourceKind, BulkItemKind>,
  backgroundRefused: Boolean,
  actions: BulkImportActions,
  modifier: Modifier = Modifier,
) {
  val done = running.progress.done
  val total = running.progress.of
  val sourceKind = running.meta
  val copy = RunningImportCopy(
    backLabel = backLabel,
    title = stringResource(sourceKind.runningTitle),
    sourceName = running.sourceName,
    readingText = stringResource(Res.string.bulk_import_reading, running.sourceName),
    progressText = pluralStringResource(Res.plurals.bulk_import_files_progress, total, done, total),
    panelIcon = sourceKind.icon.regular,
    panelTitle = stringResource(sourceKind.panelTitle),
  )
  RunningImportView(
    running = running,
    copy = copy,
    backgroundRefused = backgroundRefused,
    kindIcon = BulkItemKind::icon,
    kindLabel = BulkItemKind::label,
    onBack = actions.onBack,
    onAnswer = actions.onAnswer,
    modifier = modifier,
  )
}

@Composable
private fun FinishedBulkImport(
  backLabel: String,
  finished: ImportTaskState.Finished<BulkSourceKind, BulkImportReport, BulkImportProblem>,
  state: BulkImportUiState,
  actions: BulkImportActions,
  modifier: Modifier = Modifier,
) {
  val sourceKind = finished.meta
  val pickAnother = when (sourceKind) {
    BulkSourceKind.Folder -> actions.onPickFolder
    BulkSourceKind.SillyTavernDataFolder -> actions.onPickSillyTavernFolder
    BulkSourceKind.Zip -> actions.onPickZip
  }
  when (val outcome = finished.outcome) {
    is ImportOutcome.WithReport -> {
      val interruption = outcome.interruption(
        timeoutCount = { report -> report.failed.count { it.reason == BulkFileFailure.BackgroundTimeRanOut } },
        storageCount = { report -> report.failed.count { it.reason == BulkFileFailure.StorageFull } },
      )
      BulkImportResultContent(
        backLabel = backLabel,
        sourceName = finished.sourceName,
        sourceKind = sourceKind,
        report = outcome.report,
        interruption = interruption,
        samplers = state.samplers,
        otherImportRunning = state.otherImportRunning,
        onBack = actions.onBack,
        onPickAnother = pickAnother,
        modifier = modifier,
      )
      state.samplers.active?.let { activeOffer ->
        SamplerOfferSheet(
          offer = activeOffer,
          onPick = actions.samplers.onPick,
          onCopy = actions.samplers.onCopy,
          onDecline = actions.samplers.onDecline,
          position = state.samplers.position,
          onSkipRest = actions.samplers.onSkipRest.takeIf { state.samplers.hasMoreAfterActive },
        )
      }
    }
    is ImportOutcome.Failed -> {
      val copy = bulkWholeFailureCopy(finished.sourceName, outcome.problem)
      WholeFailureImportPage(
        backLabel = backLabel,
        title = stringResource(Res.string.bulk_import_not_imported, finished.sourceName),
        sourceName = finished.sourceName,
        headline = copy.headline,
        detail = copy.detail,
        buttonLabel = stringResource(sourceKind.chooseAnotherLabel),
        otherImportRunning = state.otherImportRunning,
        onBack = actions.onBack,
        onPickAnother = pickAnother,
        modifier = modifier,
      )
    }
  }
}

private val BulkResultStrings = ImportResultStrings(
  done = Res.string.bulk_import_done,
  doneWithFailures = Res.string.bulk_import_done_with_failures,
  doneNone = Res.string.bulk_import_done_none,
  failedPlural = Res.plurals.bulk_count_files_failed,
  timeoutHeadline = Res.plurals.bulk_timeout_headline,
  timeoutDetail = Res.string.bulk_timeout_detail,
  storageHeadline = Res.plurals.bulk_storage_ran_out_headline,
  storageDetail = Res.string.bulk_storage_ran_out_detail,
)

@Composable
private fun BulkImportResultContent(
  backLabel: String,
  sourceName: String,
  sourceKind: BulkSourceKind,
  report: BulkImportReport,
  interruption: ImportInterruption,
  samplers: BulkSamplerQueueState,
  otherImportRunning: Boolean,
  onBack: () -> Unit,
  onPickAnother: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val counts = ImportResultCounts(report.imported.size, report.skipped.size, report.failed.size)
  val extraBanner: (@Composable (Modifier) -> Unit)? = if (samplers.copyErrors.isNotEmpty()) {
    { bannerModifier ->
      Column(bannerModifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
        samplers.copyErrors.forEach { error ->
          NoteCard { NoteLine(error.failure.text(error.presetName)) }
        }
      }
    }
  } else {
    null
  }
  ImportResultView(
    backLabel = backLabel,
    sourceName = sourceName,
    strings = BulkResultStrings,
    counts = counts,
    interruption = interruption,
    importAnother = ImportAnotherAction(
      label = stringResource(sourceKind.importAnotherLabel),
      icon = sourceKind.icon.inButton,
      onClick = onPickAnother,
    ),
    otherImportRunning = otherImportRunning,
    onBack = onBack,
    rowsFor = { selected -> bulkRowsFor(selected, report, samplers.droppedNoConnectionIds) },
    modifier = modifier,
    extraBanner = extraBanner,
  )
}
