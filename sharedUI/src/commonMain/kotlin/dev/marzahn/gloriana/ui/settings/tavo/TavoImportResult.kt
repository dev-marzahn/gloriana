package dev.marzahn.gloriana.ui.settings.tavo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportReport
import dev.marzahn.gloriana.logic.tavo.TavoFailedItem
import dev.marzahn.gloriana.logic.tavo.TavoImportedItem
import dev.marzahn.gloriana.logic.tavo.TavoItemFailure
import dev.marzahn.gloriana.logic.tavo.TavoItemKind
import dev.marzahn.gloriana.logic.tavo.TavoSkippedItem
import dev.marzahn.gloriana.ui.components.BackButton
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.LineTone
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.ListRow
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PageTitle
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentWidth
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.files.GatedImportButton
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.ic_move_to_inbox_20
import dev.marzahn.gloriana.ui.resources.tavo_count_failed
import dev.marzahn.gloriana.ui.resources.tavo_count_imported
import dev.marzahn.gloriana.ui.resources.tavo_count_skipped
import dev.marzahn.gloriana.ui.resources.tavo_import_again
import dev.marzahn.gloriana.ui.resources.tavo_import_another
import dev.marzahn.gloriana.ui.resources.tavo_import_done
import dev.marzahn.gloriana.ui.resources.tavo_import_done_none
import dev.marzahn.gloriana.ui.resources.tavo_import_done_with_failures
import dev.marzahn.gloriana.ui.resources.tavo_import_meta
import dev.marzahn.gloriana.ui.resources.tavo_kind_group_header
import dev.marzahn.gloriana.ui.resources.tavo_segment_failed
import dev.marzahn.gloriana.ui.resources.tavo_segment_imported
import dev.marzahn.gloriana.ui.resources.tavo_segment_skipped
import dev.marzahn.gloriana.ui.resources.tavo_storage_ran_out_detail
import dev.marzahn.gloriana.ui.resources.tavo_storage_ran_out_headline
import dev.marzahn.gloriana.ui.resources.tavo_timeout_detail
import dev.marzahn.gloriana.ui.resources.tavo_timeout_headline
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private enum class ResultSegment { Imported, Skipped, Failed }

private sealed interface ResultRow {
  val key: String
  val kind: TavoItemKind

  data class Header(override val kind: TavoItemKind, val count: Int) : ResultRow {
    override val key: String = "group-${kind.name}"
  }

  data class Imported(val index: Int, val item: TavoImportedItem) : ResultRow {
    override val key: String = "imported-${item.kind.name}-$index"
    override val kind: TavoItemKind get() = item.kind
  }

  data class Skipped(val index: Int, val item: TavoSkippedItem) : ResultRow {
    override val key: String = "skipped-${item.kind.name}-$index"
    override val kind: TavoItemKind get() = item.kind
  }

  data class Failed(val index: Int, val item: TavoFailedItem) : ResultRow {
    override val key: String = "failed-${item.kind.name}-$index"
    override val kind: TavoItemKind get() = item.kind
  }
}

internal sealed interface ImportInterruption {
  data object None : ImportInterruption

  data class BackgroundTimedOut(val count: Int) : ImportInterruption

  data class StorageRanOut(val count: Int) : ImportInterruption
}

@Composable
internal fun TavoImportResultContent(
  fileName: String,
  report: TavoBackupImportReport,
  interruption: ImportInterruption,
  otherImportRunning: Boolean,
  onBack: () -> Unit,
  onPickAnother: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val gutter = GlorianaTheme.gutter
  val onWorkbench = GlorianaTheme.widthClass.navigation == Navigation.Workbench
  val initialSegment = initialSegmentOf(report)
  var selected by rememberSaveable(fileName, report.imported.size, report.skipped.size, report.failed.size) {
    mutableStateOf(initialSegment)
  }
  val rows = remember(selected, report) { rowsFor(selected, report) }
  val heading = resultHeading(report)
  val meta = resultMeta(fileName, report)
  LazyColumn(
    modifier.fillMaxSize(),
    contentPadding = PaddingValues(gutter),
    verticalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    if (!onWorkbench) {
      item(key = "back", contentType = "back") {
        BackButton(stringResource(Res.string.destination_settings), onBack)
      }
    }
    item(key = "header", contentType = "header") {
      PageTitle(heading, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, intro = meta)
    }
    interruptedBanner(interruption, otherImportRunning, onPickAnother)
    item(key = "segments", contentType = "segments") {
      ResultSegments(report, selected) { selected = it }
    }
    item(key = "pick-another", contentType = "action") {
      GatedImportButton(
        stringResource(Res.string.tavo_import_another),
        onPickAnother,
        disabled = otherImportRunning,
        icon = Res.drawable.ic_move_to_inbox_20,
      )
    }
    resultRows(rows)
  }
}

private fun LazyListScope.interruptedBanner(
  interruption: ImportInterruption,
  otherImportRunning: Boolean,
  onPickAnother: () -> Unit,
) {
  when (interruption) {
    ImportInterruption.None -> Unit
    is ImportInterruption.BackgroundTimedOut -> item(key = "timeout-note", contentType = "note") {
      ImportInterruptedNote(
        headline = pluralStringResource(Res.plurals.tavo_timeout_headline, interruption.count, interruption.count),
        detail = stringResource(Res.string.tavo_timeout_detail),
        enabled = !otherImportRunning,
        onImportAgain = onPickAnother,
      )
    }
    is ImportInterruption.StorageRanOut -> item(key = "storage-note", contentType = "note") {
      ImportInterruptedNote(
        headline = pluralStringResource(
          Res.plurals.tavo_storage_ran_out_headline,
          interruption.count,
          interruption.count,
        ),
        detail = stringResource(Res.string.tavo_storage_ran_out_detail),
        enabled = !otherImportRunning,
        onImportAgain = onPickAnother,
      )
    }
  }
}

@Composable
private fun ImportInterruptedNote(
  headline: String,
  detail: String,
  enabled: Boolean,
  onImportAgain: () -> Unit,
) {
  NoteCard {
    NoteLine(boldThenPlain(headline, detail))
    GatedImportButton(stringResource(Res.string.tavo_import_again), onImportAgain, disabled = !enabled)
  }
}

@Composable
private fun ResultSegments(
  report: TavoBackupImportReport,
  selected: ResultSegment,
  onSelect: (ResultSegment) -> Unit,
) {
  val segments = listOf(
    Segment(
      ResultSegment.Imported,
      stringResource(Res.string.tavo_segment_imported, report.imported.size),
      enabled = report.imported.isNotEmpty(),
    ),
    Segment(
      ResultSegment.Skipped,
      stringResource(Res.string.tavo_segment_skipped, report.skipped.size),
      enabled = report.skipped.isNotEmpty(),
    ),
    Segment(
      ResultSegment.Failed,
      stringResource(Res.string.tavo_segment_failed, report.failed.size),
      enabled = report.failed.isNotEmpty(),
    ),
  )
  SegmentedControl(segments, selected, onSelect, width = SegmentWidth.FillingWhereItFits)
}

private fun LazyListScope.resultRows(rows: List<ResultRow>) {
  items(rows, key = { it.key }, contentType = { it::class.simpleName }) { row ->
    when (row) {
      is ResultRow.Header -> GroupLabel(
        stringResource(Res.string.tavo_kind_group_header, stringResource(row.kind.label), row.count),
        inset = 0.dp,
      )
      is ResultRow.Imported -> ListRow(
        name = itemTitle(row.item.kind, row.item.name),
        line = importedLine(row.item)?.let { RowLine.Plain(it) },
        onClick = null,
        avatar = { RowTile(row.item.kind.icon, ListDensity.Screen) },
      )
      is ResultRow.Skipped -> ListRow(
        name = itemTitle(row.item.kind, row.item.name),
        line = RowLine.Explanation(skippedLine(row.item)),
        onClick = null,
        avatar = { RowTile(row.item.kind.icon, ListDensity.Screen) },
      )
      is ResultRow.Failed -> ListRow(
        name = itemTitle(row.item.kind, row.item.name),
        line = RowLine.Explanation(failedLine(row.item), LineTone.Danger),
        onClick = null,
        avatar = { RowTile(row.item.kind.icon, ListDensity.Screen) },
      )
    }
  }
}

@Composable
private fun resultHeading(report: TavoBackupImportReport): String = when {
  report.imported.isEmpty() && report.skipped.isEmpty() && report.failed.isNotEmpty() ->
    stringResource(Res.string.tavo_import_done_none)
  report.failed.isNotEmpty() -> stringResource(Res.string.tavo_import_done_with_failures)
  else -> stringResource(Res.string.tavo_import_done)
}

@Composable
private fun resultMeta(fileName: String, report: TavoBackupImportReport): String = stringResource(
  Res.string.tavo_import_meta,
  fileName,
  pluralStringResource(Res.plurals.tavo_count_imported, report.imported.size, report.imported.size),
  pluralStringResource(Res.plurals.tavo_count_skipped, report.skipped.size, report.skipped.size),
  pluralStringResource(Res.plurals.tavo_count_failed, report.failed.size, report.failed.size),
)

private fun initialSegmentOf(report: TavoBackupImportReport): ResultSegment = when {
  report.failed.isNotEmpty() -> ResultSegment.Failed
  report.imported.isNotEmpty() -> ResultSegment.Imported
  report.skipped.isNotEmpty() -> ResultSegment.Skipped
  else -> ResultSegment.Imported
}

private fun rowsFor(segment: ResultSegment, report: TavoBackupImportReport): List<ResultRow> = when (segment) {
  ResultSegment.Imported -> groupedRows(report.imported, TavoImportedItem::kind) { index, item ->
    ResultRow.Imported(index, item)
  }
  ResultSegment.Skipped -> groupedRows(report.skipped, TavoSkippedItem::kind) { index, item ->
    ResultRow.Skipped(index, item)
  }
  ResultSegment.Failed -> groupedRows(report.failed, TavoFailedItem::kind) { index, item ->
    ResultRow.Failed(index, item)
  }
}

private fun <T> groupedRows(
  items: List<T>,
  kindOf: (T) -> TavoItemKind,
  rowOf: (Int, T) -> ResultRow,
): List<ResultRow> {
  val byKind = items.withIndex().groupBy { kindOf(it.value) }
  return buildList {
    for (kind in TavoItemKind.entries) {
      val group = byKind[kind] ?: continue
      add(ResultRow.Header(kind, group.size))
      group.forEach { (index, item) -> add(rowOf(index, item)) }
    }
  }
}
