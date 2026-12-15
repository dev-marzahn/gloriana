package dev.marzahn.gloriana.ui.settings.tavo

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportOutcome
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportReport
import dev.marzahn.gloriana.logic.tavo.TavoBackupProblem
import dev.marzahn.gloriana.logic.tavo.TavoItemFailure
import dev.marzahn.gloriana.logic.tavo.TavoItemKind
import dev.marzahn.gloriana.logic.tavo.TavoKindProgress
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.InfoBox
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageTitle
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.RunningDot
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.files.GatedImportButton
import dev.marzahn.gloriana.ui.files.rememberFilePicker
import dev.marzahn.gloriana.ui.library.AlreadyInLibrarySheet
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalDetailColumnInset
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_info_20
import dev.marzahn.gloriana.ui.resources.ic_move_to_inbox_20
import dev.marzahn.gloriana.ui.resources.import_choose_another
import dev.marzahn.gloriana.ui.resources.tavo_import_announce_kind
import dev.marzahn.gloriana.ui.resources.tavo_import_background_refused
import dev.marzahn.gloriana.ui.resources.tavo_import_items_progress
import dev.marzahn.gloriana.ui.resources.tavo_import_kind_count
import dev.marzahn.gloriana.ui.resources.tavo_import_not_imported
import dev.marzahn.gloriana.ui.resources.tavo_import_page_running
import dev.marzahn.gloriana.ui.resources.tavo_import_panel_title
import dev.marzahn.gloriana.ui.resources.tavo_import_progress_label
import dev.marzahn.gloriana.ui.resources.tavo_import_reading
import dev.marzahn.gloriana.ui.resources.tavo_import_waiting_answer
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.withTabularFigures
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private val ProgressBarHeight = 6.dp
private val KindIconSize = 20.dp
private val DoneCheckSize = 18.dp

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
    is ImportTaskState.Running -> {
      RunningTavoImportPage(
        running = importState,
        backgroundRefused = state.backgroundRefused,
        onBack = onBack,
        modifier = modifier,
      )
      importState.question?.let { question ->
        AlreadyInLibrarySheet(question, onAnswer)
      }
    }
    is ImportTaskState.Finished -> when (val outcome = importState.outcome) {
      is ImportOutcome.Completed,
      is ImportOutcome.Cut,
      -> {
        val (report, interruption) = outcome.reportAndInterruption()
        TavoImportResultContent(
          fileName = importState.sourceName,
          report = report,
          interruption = interruption,
          otherImportRunning = state.otherImportRunning,
          onBack = onBack,
          onPickAnother = onPickFile,
          modifier = modifier,
        )
      }
      is ImportOutcome.Failed -> WholeFailurePage(
        fileName = importState.sourceName,
        problem = outcome.problem,
        otherImportRunning = state.otherImportRunning,
        onBack = onBack,
        onPickAnother = onPickFile,
        modifier = modifier,
      )
    }
  }
}

private fun TavoBackupImportOutcome.reportAndInterruption(): Pair<TavoBackupImportReport, ImportInterruption> {
  val report = when (this) {
    is ImportOutcome.Completed -> report
    is ImportOutcome.Cut -> report
    is ImportOutcome.Failed -> error("Expected report outcome")
  }
  val timeoutCount = report.failed.count { it.reason == TavoItemFailure.BackgroundTimeRanOut }
  val storageCount = report.failed.count { it.reason == TavoItemFailure.StorageFull }
  val interruption = when {
    this is ImportOutcome.Cut && timeoutCount > 0 -> ImportInterruption.BackgroundTimedOut(timeoutCount)
    storageCount > 0 -> ImportInterruption.StorageRanOut(storageCount)
    else -> ImportInterruption.None
  }
  return report to interruption
}

@Composable
private fun RunningTavoImportPage(
  running: ImportTaskState.Running<Unit, TavoItemKind>,
  backgroundRefused: Boolean,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  DetailPage(
    PageBack(stringResource(Res.string.destination_settings), onBack),
    modifier.padding(horizontal = LocalDetailColumnInset.current),
  ) {
    PageTitle(stringResource(Res.string.tavo_import_page_running), intro = running.sourceName)
    if (backgroundRefused) {
      InfoBox(Res.drawable.ic_info_20, Res.string.tavo_import_background_refused, liveRegion = LiveRegionMode.Polite)
    }
    if (running.reading) {
      RunningLine(stringResource(Res.string.tavo_import_reading))
    } else {
      ProgressSection(running)
    }
  }
}

@Composable
private fun ProgressSection(running: ImportTaskState.Running<Unit, TavoItemKind>) {
  val spacing = GlorianaTheme.spacing
  val colors = GlorianaTheme.colors
  val done = running.progress.done
  val total = running.progress.of
  val fraction = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
  val animatedFraction by animateFloatAsState(fraction, GlorianaTheme.motion.standard.tween())
  val barLabel = stringResource(Res.string.tavo_import_progress_label)
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      Text(
        stringResource(Res.string.tavo_import_items_progress, done, total),
        style = GlorianaTheme.type.material.labelLarge.withTabularFigures(),
        color = colors.text,
      )
      LinearProgressIndicator(
        progress = { animatedFraction },
        modifier = Modifier
          .fillMaxWidth()
          .height(ProgressBarHeight)
          .semantics {
            contentDescription = barLabel
            progressBarRangeInfo = ProgressBarRangeInfo(done.toFloat(), 0f..maxOf(1, total).toFloat())
          },
        color = colors.accent,
        trackColor = colors.surface3,
        strokeCap = StrokeCap.Round,
        drawStopIndicator = {},
        gapSize = 0.dp,
      )
    }
    if (running.kinds.isNotEmpty()) {
      Panel(
        icon = Res.drawable.ic_move_to_inbox_20,
        title = stringResource(Res.string.tavo_import_panel_title),
        rows = running.kinds.map { kind ->
          { KindProgressRow(progress = kind, waitingForAnswer = kind.active && running.question != null) }
        },
      )
    }
  }
}

@Composable
private fun KindProgressRow(progress: TavoKindProgress, waitingForAnswer: Boolean) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val kindLabel = stringResource(progress.kind.label)
  val liveModifier = if (progress.active) {
    val announcement = stringResource(Res.string.tavo_import_announce_kind, kindLabel, progress.total)
    Modifier.semantics {
      liveRegion = LiveRegionMode.Polite
      contentDescription = announcement
    }
  } else {
    Modifier
  }
  Row(
    Modifier.fillMaxWidth().then(liveModifier),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Icon(
      painterResource(progress.kind.icon),
      null,
      Modifier.size(KindIconSize),
      tint = if (progress.active) colors.accentText else colors.textMuted,
    )
    Text(
      kindLabel,
      Modifier.weight(1f),
      style = GlorianaTheme.type.material.bodyLarge,
      color = colors.text,
    )
    KindProgressTrailing(progress, waitingForAnswer)
  }
}

@Composable
private fun KindProgressTrailing(progress: TavoKindProgress, waitingForAnswer: Boolean) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val completed = !progress.active && progress.done >= progress.total
  val count = stringResource(Res.string.tavo_import_kind_count, progress.done, progress.total)
  val label = if (waitingForAnswer) stringResource(Res.string.tavo_import_waiting_answer) else count
  val style = if (waitingForAnswer) type.bodyMedium else type.bodyMedium.withTabularFigures()
  val textColor = if (waitingForAnswer || progress.active) colors.accentText else colors.textMuted
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
  ) {
    when {
      waitingForAnswer || progress.active -> RunningDot()
      completed -> Icon(
        painterResource(Res.drawable.ic_check_20),
        null,
        Modifier.size(DoneCheckSize),
        tint = colors.textSubtle,
      )
    }
    Text(label, style = style, color = textColor)
  }
}

@Composable
private fun WholeFailurePage(
  fileName: String,
  problem: TavoBackupProblem,
  otherImportRunning: Boolean,
  onBack: () -> Unit,
  onPickAnother: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val copy = wholeFailureCopy(fileName, problem)
  DetailPage(
    PageBack(stringResource(Res.string.destination_settings), onBack),
    modifier.padding(horizontal = LocalDetailColumnInset.current),
  ) {
    PageTitle(
      stringResource(Res.string.tavo_import_not_imported),
      Modifier.semantics { liveRegion = LiveRegionMode.Polite },
      intro = fileName,
    )
    NoteCard {
      NoteLine(boldThenPlain(copy.headline, copy.detail))
      GatedImportButton(
        stringResource(Res.string.import_choose_another),
        onPickAnother,
        disabled = otherImportRunning,
      )
    }
  }
}
