package dev.marzahn.gloriana.ui.settings.tavo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportReport
import dev.marzahn.gloriana.logic.tavo.TavoItemKind
import dev.marzahn.gloriana.ui.components.LineTone
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.importing.ImportAnotherAction
import dev.marzahn.gloriana.ui.importing.ImportInterruption
import dev.marzahn.gloriana.ui.importing.ImportInterruptionNote
import dev.marzahn.gloriana.ui.importing.ImportResultCounts
import dev.marzahn.gloriana.ui.importing.ImportResultPage
import dev.marzahn.gloriana.ui.importing.ImportResultRow
import dev.marzahn.gloriana.ui.importing.ImportResultSegment
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.ic_move_to_inbox_20
import dev.marzahn.gloriana.ui.resources.import_again
import dev.marzahn.gloriana.ui.resources.import_count_imported
import dev.marzahn.gloriana.ui.resources.import_count_skipped
import dev.marzahn.gloriana.ui.resources.import_result_meta
import dev.marzahn.gloriana.ui.resources.tavo_count_failed
import dev.marzahn.gloriana.ui.resources.tavo_import_another
import dev.marzahn.gloriana.ui.resources.tavo_import_done
import dev.marzahn.gloriana.ui.resources.tavo_import_done_none
import dev.marzahn.gloriana.ui.resources.tavo_import_done_with_failures
import dev.marzahn.gloriana.ui.resources.tavo_storage_ran_out_detail
import dev.marzahn.gloriana.ui.resources.tavo_storage_ran_out_headline
import dev.marzahn.gloriana.ui.resources.tavo_timeout_detail
import dev.marzahn.gloriana.ui.resources.tavo_timeout_headline
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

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
  val counts = ImportResultCounts(report.imported.size, report.skipped.size, report.failed.size)
  var selected by rememberSaveable(fileName, counts.imported, counts.skipped, counts.failed) {
    mutableStateOf(counts.initialSegment())
  }
  ImportResultPage(
    backLabel = stringResource(Res.string.destination_settings),
    heading = resultHeading(report),
    meta = resultMeta(fileName, report),
    counts = counts,
    selected = selected,
    onSelect = { selected = it },
    interruptionNote = interruptionNoteOf(interruption, onPickAnother),
    importAnother = ImportAnotherAction(
      label = stringResource(Res.string.tavo_import_another),
      icon = Res.drawable.ic_move_to_inbox_20,
      onClick = onPickAnother,
    ),
    otherImportRunning = otherImportRunning,
    rows = rowsFor(selected, report),
    onBack = onBack,
    modifier = modifier,
  )
}

@Composable
private fun interruptionNoteOf(interruption: ImportInterruption, onPickAnother: () -> Unit): ImportInterruptionNote? =
  when (interruption) {
    ImportInterruption.None -> null
    is ImportInterruption.BackgroundTimedOut -> ImportInterruptionNote(
      headline = pluralStringResource(Res.plurals.tavo_timeout_headline, interruption.count, interruption.count),
      detail = stringResource(Res.string.tavo_timeout_detail),
      buttonLabel = stringResource(Res.string.import_again),
      onClick = onPickAnother,
    )
    is ImportInterruption.StorageRanOut -> ImportInterruptionNote(
      headline = pluralStringResource(
        Res.plurals.tavo_storage_ran_out_headline,
        interruption.count,
        interruption.count,
      ),
      detail = stringResource(Res.string.tavo_storage_ran_out_detail),
      buttonLabel = stringResource(Res.string.import_again),
      onClick = onPickAnother,
    )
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
  Res.string.import_result_meta,
  fileName,
  pluralStringResource(Res.plurals.import_count_imported, report.imported.size, report.imported.size),
  pluralStringResource(Res.plurals.import_count_skipped, report.skipped.size, report.skipped.size),
  pluralStringResource(Res.plurals.tavo_count_failed, report.failed.size, report.failed.size),
)

@Composable
private fun rowsFor(segment: ImportResultSegment, report: TavoBackupImportReport): List<ImportResultRow> =
  when (segment) {
    ImportResultSegment.Imported -> groupedRows(report.imported, { it.kind }) { index, item ->
      ImportResultRow.Item(
        key = "imported-${item.kind.name}-$index",
        icon = item.kind.icon,
        title = itemTitle(item.kind, item.name),
        line = importedLine(item)?.let { RowLine.Plain(it) },
      )
    }
    ImportResultSegment.Skipped -> groupedRows(report.skipped, { it.kind }) { index, item ->
      ImportResultRow.Item(
        key = "skipped-${item.kind.name}-$index",
        icon = item.kind.icon,
        title = itemTitle(item.kind, item.name),
        line = RowLine.Explanation(skippedLine(item)),
      )
    }
    ImportResultSegment.Failed -> groupedRows(report.failed, { it.kind }) { index, item ->
      ImportResultRow.Item(
        key = "failed-${item.kind.name}-$index",
        icon = item.kind.icon,
        title = itemTitle(item.kind, item.name),
        line = RowLine.Explanation(failedLine(item), LineTone.Danger),
      )
    }
  }

@Composable
private fun <T> groupedRows(
  items: List<T>,
  kindOf: (T) -> TavoItemKind,
  rowOf: @Composable (Int, T) -> ImportResultRow,
): List<ImportResultRow> {
  val byKind = items.withIndex().groupBy { kindOf(it.value) }
  return buildList {
    for (kind in TavoItemKind.entries) {
      val group = byKind[kind] ?: continue
      add(ImportResultRow.Header("group-${kind.name}", stringResource(kind.label), group.size))
      for ((index, item) in group) {
        add(rowOf(index, item))
      }
    }
  }
}
