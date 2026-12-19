package dev.marzahn.gloriana.ui.importing

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.ui.components.BackButton
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.InfoBox
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.PageTitle
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.RunningDot
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentWidth
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.files.GatedImportButton
import dev.marzahn.gloriana.ui.navigation.LocalDetailColumnInset
import dev.marzahn.gloriana.ui.navigation.PinnedHeaderSeparator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_info_20
import dev.marzahn.gloriana.ui.resources.import_announce_kind
import dev.marzahn.gloriana.ui.resources.import_background_refused_detail
import dev.marzahn.gloriana.ui.resources.import_kind_count
import dev.marzahn.gloriana.ui.resources.import_kind_group_header
import dev.marzahn.gloriana.ui.resources.import_progress_label
import dev.marzahn.gloriana.ui.resources.import_segment_failed
import dev.marzahn.gloriana.ui.resources.import_segment_imported
import dev.marzahn.gloriana.ui.resources.import_segment_skipped
import dev.marzahn.gloriana.ui.resources.import_waiting_answer
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import dev.marzahn.gloriana.ui.theme.withTabularFigures
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val ProgressBarHeight = 6.dp
private val KindIconSize = 20.dp
private val DoneCheckSize = 18.dp

data class ImportKindRow(
  val icon: DrawableResource,
  val label: String,
  val done: Int,
  val total: Int,
  val active: Boolean,
  val waitingForAnswer: Boolean,
)

enum class ImportResultSegment {
  Imported,
  Skipped,
  Failed,
}

sealed interface ImportResultRow {
  val key: String

  data class Header(override val key: String, val label: String, val count: Int) : ImportResultRow

  data class Item(
    override val key: String,
    val icon: DrawableResource,
    val title: String,
    val line: RowLine?,
  ) : ImportResultRow
}

data class ImportResultCounts(
  val imported: Int,
  val skipped: Int,
  val failed: Int,
) {
  fun initialSegment(): ImportResultSegment = when {
    failed > 0 -> ImportResultSegment.Failed
    imported > 0 -> ImportResultSegment.Imported
    skipped > 0 -> ImportResultSegment.Skipped
    else -> ImportResultSegment.Imported
  }
}

sealed interface ImportInterruption {
  data object None : ImportInterruption

  data class BackgroundTimedOut(val count: Int) : ImportInterruption

  data class StorageRanOut(val count: Int) : ImportInterruption
}

internal fun <Report, Problem> ImportOutcome<Report, Problem>.interruption(
  timeoutCount: (Report) -> Int,
  storageCount: (Report) -> Int,
): ImportInterruption = when (this) {
  is ImportOutcome.WithReport -> {
    val timeout = if (this is ImportOutcome.Cut) timeoutCount(report) else 0
    val storage = storageCount(report)
    when {
      timeout > 0 -> ImportInterruption.BackgroundTimedOut(timeout)
      storage > 0 -> ImportInterruption.StorageRanOut(storage)
      else -> ImportInterruption.None
    }
  }
  is ImportOutcome.Failed -> ImportInterruption.None
}

data class ImportInterruptionNote(
  val headline: String,
  val detail: String,
  val buttonLabel: String,
  val onClick: () -> Unit,
)

data class ImportAnotherAction(
  val label: String,
  val icon: DrawableResource,
  val onClick: () -> Unit,
)

data class RunningImportCopy(
  val backLabel: String,
  val title: String,
  val sourceName: String,
  val readingText: String,
  val progressText: String,
  val panelIcon: DrawableResource,
  val panelTitle: String,
)

@Composable
fun RunningImportPage(
  copy: RunningImportCopy,
  backgroundRefused: Boolean,
  reading: Boolean,
  done: Int,
  total: Int,
  kinds: List<ImportKindRow>,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  DetailPage(
    PageBack(copy.backLabel, onBack),
    modifier,
  ) {
    PageTitle(copy.title, intro = copy.sourceName)
    if (backgroundRefused) {
      InfoBox(Res.drawable.ic_info_20, Res.string.import_background_refused_detail, liveRegion = LiveRegionMode.Polite)
    }
    if (reading) {
      RunningLine(copy.readingText)
    } else {
      ImportProgressSection(
        progressText = copy.progressText,
        done = done,
        total = total,
        panelIcon = copy.panelIcon,
        panelTitle = copy.panelTitle,
        kinds = kinds,
      )
    }
  }
}

@Composable
private fun ImportProgressSection(
  progressText: String,
  done: Int,
  total: Int,
  panelIcon: DrawableResource,
  panelTitle: String,
  kinds: List<ImportKindRow>,
) {
  val spacing = GlorianaTheme.spacing
  val colors = GlorianaTheme.colors
  val fraction = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
  val animatedFraction by animateFloatAsState(fraction, GlorianaTheme.motion.spatial.fast.specWithoutOvershoot())
  val barLabel = stringResource(Res.string.import_progress_label)
  Column(verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      Text(
        progressText,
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
    if (kinds.isNotEmpty()) {
      Panel(
        icon = panelIcon,
        title = panelTitle,
        rows = kinds.map { row -> { ImportKindProgressRow(row) } },
      )
    }
  }
}

@Composable
private fun ImportKindProgressRow(row: ImportKindRow) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val liveModifier = if (row.active) {
    val announcement = stringResource(Res.string.import_announce_kind, row.label, row.total)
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
      painterResource(row.icon),
      null,
      Modifier.size(KindIconSize),
      tint = if (row.active) colors.accentText else colors.textMuted,
    )
    Text(
      row.label,
      Modifier.weight(1f),
      style = GlorianaTheme.type.material.bodyLarge,
      color = colors.text,
    )
    ImportKindTrailing(row)
  }
}

@Composable
private fun ImportKindTrailing(row: ImportKindRow) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val completed = !row.active && row.done >= row.total
  val count = stringResource(Res.string.import_kind_count, row.done, row.total)
  val label = if (row.waitingForAnswer) stringResource(Res.string.import_waiting_answer) else count
  val style = if (row.waitingForAnswer) type.bodyMedium else type.bodyMedium.withTabularFigures()
  val textColor = if (row.waitingForAnswer || row.active) colors.accentText else colors.textMuted
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
  ) {
    when {
      row.waitingForAnswer || row.active -> RunningDot()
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
fun ImportResultPage(
  backLabel: String,
  heading: String,
  meta: String,
  counts: ImportResultCounts,
  selected: ImportResultSegment,
  onSelect: (ImportResultSegment) -> Unit,
  interruptionNote: ImportInterruptionNote?,
  importAnother: ImportAnotherAction,
  otherImportRunning: Boolean,
  rows: List<ImportResultRow>,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  extraBanner: (@Composable (Modifier) -> Unit)? = null,
) {
  val spacing = GlorianaTheme.spacing
  val gutter = GlorianaTheme.gutter
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val contentInset = gutter + LocalDetailColumnInset.current
  val listState = rememberLazyListState()
  Column(modifier.fillMaxSize().background(GlorianaTheme.colors.canvas)) {
    if (!onWorkbench) {
      Box(Modifier.fillMaxWidth().background(GlorianaTheme.colors.canvas)) {
        BackButton(backLabel, onBack, Modifier.padding(horizontal = contentInset))
      }
    }
    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
      LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(top = spacing.s8, bottom = gutter),
      ) {
        item(key = "header", contentType = "header") {
          val horizontalInset = Modifier.padding(horizontal = contentInset)
          Column(verticalArrangement = Arrangement.spacedBy(spacing.s12)) {
            PageTitle(heading, horizontalInset.semantics { liveRegion = LiveRegionMode.Polite }, intro = meta)
            extraBanner?.invoke(horizontalInset)
            interruptionNote?.let { note ->
              NoteCard(horizontalInset) {
                NoteLine(boldThenPlain(note.headline, note.detail))
                GatedImportButton(note.buttonLabel, note.onClick, disabled = otherImportRunning)
              }
            }
            ImportResultSegments(counts, selected, contentInset, onSelect)
            GatedImportButton(
              importAnother.label,
              importAnother.onClick,
              disabled = otherImportRunning,
              modifier = horizontalInset,
              icon = importAnother.icon,
            )
          }
        }
        importResultRows(rows, contentInset)
      }
      PinnedHeaderSeparator(listState, Modifier.fillMaxWidth())
    }
  }
}

@Composable
private fun ImportResultSegments(
  counts: ImportResultCounts,
  selected: ImportResultSegment,
  edgePadding: Dp,
  onSelect: (ImportResultSegment) -> Unit,
) {
  val segments = listOf(
    Segment(
      ImportResultSegment.Imported,
      stringResource(Res.string.import_segment_imported, counts.imported),
      enabled = counts.imported > 0,
    ),
    Segment(
      ImportResultSegment.Skipped,
      stringResource(Res.string.import_segment_skipped, counts.skipped),
      enabled = counts.skipped > 0,
    ),
    Segment(
      ImportResultSegment.Failed,
      stringResource(Res.string.import_segment_failed, counts.failed),
      enabled = counts.failed > 0,
    ),
  )
  SegmentedControl(segments, selected, onSelect, width = SegmentWidth.FillingWhereItFits, edgePadding = edgePadding)
}

private fun LazyListScope.importResultRows(rows: List<ImportResultRow>, contentInset: Dp) {
  items(rows, key = { it.key }, contentType = { it::class.simpleName }) { row ->
    when (row) {
      is ImportResultRow.Header -> GroupLabel(
        stringResource(Res.string.import_kind_group_header, row.label, row.count),
        inset = 0.dp,
        modifier = Modifier.padding(horizontal = contentInset),
      )
      is ImportResultRow.Item -> ListRow(
        name = row.title,
        line = row.line,
        onClick = null,
        density = ListDensity.Pane,
        avatar = { RowTile(row.icon, ListDensity.Pane) },
        modifier = Modifier.padding(horizontal = contentInset),
      )
    }
  }
}

@Composable
fun WholeFailureImportPage(
  backLabel: String,
  title: String,
  sourceName: String,
  headline: String,
  detail: String?,
  buttonLabel: String,
  otherImportRunning: Boolean,
  onBack: () -> Unit,
  onPickAnother: () -> Unit,
  modifier: Modifier = Modifier,
) {
  DetailPage(
    PageBack(backLabel, onBack),
    modifier,
  ) {
    PageTitle(
      title,
      Modifier.semantics { liveRegion = LiveRegionMode.Polite },
      intro = sourceName,
    )
    NoteCard {
      NoteLine(boldThenPlain(headline, detail))
      GatedImportButton(buttonLabel, onPickAnother, disabled = otherImportRunning)
    }
  }
}
