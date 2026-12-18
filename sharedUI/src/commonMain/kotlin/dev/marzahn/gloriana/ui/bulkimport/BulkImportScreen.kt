package dev.marzahn.gloriana.ui.bulkimport

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import dev.marzahn.gloriana.ui.importing.ImportInterruptionNote
import dev.marzahn.gloriana.ui.importing.ImportKindRow
import dev.marzahn.gloriana.ui.importing.ImportResultCounts
import dev.marzahn.gloriana.ui.importing.ImportResultPage
import dev.marzahn.gloriana.ui.importing.RunningImportCopy
import dev.marzahn.gloriana.ui.importing.RunningImportPage
import dev.marzahn.gloriana.ui.importing.WholeFailureImportPage
import dev.marzahn.gloriana.ui.importing.interruption
import dev.marzahn.gloriana.ui.library.AlreadyInLibrarySheet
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
import dev.marzahn.gloriana.ui.resources.import_again
import dev.marzahn.gloriana.ui.resources.import_count_imported
import dev.marzahn.gloriana.ui.resources.import_count_skipped
import dev.marzahn.gloriana.ui.resources.import_result_meta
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
    onPickOfferChoice = viewModel::pickOfferChoice,
    onCopyOffer = viewModel::copyOffer,
    onDeclineOffer = viewModel::declineOffer,
    onSkipRemainingOffers = viewModel::skipRemainingOffers,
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
    ImportTaskState.Idle -> LaunchedEffect(Unit) { latestOnBack() }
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
    panelIcon = sourceKind.icon,
    panelTitle = stringResource(sourceKind.panelTitle),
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
  RunningImportPage(
    copy = copy,
    backgroundRefused = backgroundRefused,
    reading = running.reading,
    done = done,
    total = total,
    kinds = kinds,
    onBack = actions.onBack,
    modifier = modifier,
  )
  running.question?.let { question -> AlreadyInLibrarySheet(question, actions.onAnswer) }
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
          onPick = actions.onPickOfferChoice,
          onCopy = actions.onCopyOffer,
          onDecline = actions.onDeclineOffer,
          position = state.samplers.position,
          onSkipRest = actions.onSkipRemainingOffers.takeIf { state.samplers.hasMoreAfterActive },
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
  var selected by rememberSaveable(sourceName, counts.imported, counts.skipped, counts.failed) {
    mutableStateOf(counts.initialSegment())
  }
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
  ImportResultPage(
    backLabel = backLabel,
    heading = bulkResultHeading(sourceName, report),
    meta = bulkResultMeta(sourceName, report),
    counts = counts,
    selected = selected,
    onSelect = { selected = it },
    interruptionNote = bulkInterruptionNote(sourceName, interruption, onPickAnother),
    importAnother = ImportAnotherAction(
      label = stringResource(sourceKind.importAnotherLabel),
      icon = sourceKind.icon,
      onClick = onPickAnother,
    ),
    otherImportRunning = otherImportRunning,
    rows = bulkRowsFor(selected, report, samplers.droppedNoConnectionIds),
    onBack = onBack,
    modifier = modifier,
    extraBanner = extraBanner,
  )
}

@Composable
private fun bulkInterruptionNote(
  sourceName: String,
  interruption: ImportInterruption,
  onPickAnother: () -> Unit,
): ImportInterruptionNote? = when (interruption) {
  ImportInterruption.None -> null
  is ImportInterruption.BackgroundTimedOut -> ImportInterruptionNote(
    headline = pluralStringResource(Res.plurals.bulk_timeout_headline, interruption.count, interruption.count),
    detail = stringResource(Res.string.bulk_timeout_detail, sourceName),
    buttonLabel = stringResource(Res.string.import_again),
    onClick = onPickAnother,
  )
  is ImportInterruption.StorageRanOut -> ImportInterruptionNote(
    headline = pluralStringResource(Res.plurals.bulk_storage_ran_out_headline, interruption.count, interruption.count),
    detail = stringResource(Res.string.bulk_storage_ran_out_detail, sourceName),
    buttonLabel = stringResource(Res.string.import_again),
    onClick = onPickAnother,
  )
}

@Composable
private fun bulkResultHeading(sourceName: String, report: BulkImportReport): String = when {
  report.imported.isEmpty() && report.skipped.isEmpty() && report.failed.isNotEmpty() ->
    stringResource(Res.string.bulk_import_done_none, sourceName)
  report.failed.isNotEmpty() -> stringResource(Res.string.bulk_import_done_with_failures, sourceName)
  else -> stringResource(Res.string.bulk_import_done, sourceName)
}

@Composable
private fun bulkResultMeta(sourceName: String, report: BulkImportReport): String = stringResource(
  Res.string.import_result_meta,
  sourceName,
  pluralStringResource(Res.plurals.import_count_imported, report.imported.size, report.imported.size),
  pluralStringResource(Res.plurals.import_count_skipped, report.skipped.size, report.skipped.size),
  pluralStringResource(Res.plurals.bulk_count_files_failed, report.failed.size, report.failed.size),
)
