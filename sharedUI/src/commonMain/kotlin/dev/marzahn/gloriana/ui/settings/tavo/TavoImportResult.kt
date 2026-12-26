package dev.marzahn.gloriana.ui.settings.tavo

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportReport
import dev.marzahn.gloriana.logic.tavo.TavoItemKind
import dev.marzahn.gloriana.ui.components.LineTone
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.importing.ImportAnotherAction
import dev.marzahn.gloriana.ui.importing.ImportInterruption
import dev.marzahn.gloriana.ui.importing.ImportResultCounts
import dev.marzahn.gloriana.ui.importing.ImportResultRow
import dev.marzahn.gloriana.ui.importing.ImportResultSegment
import dev.marzahn.gloriana.ui.importing.ImportResultStrings
import dev.marzahn.gloriana.ui.importing.ImportResultView
import dev.marzahn.gloriana.ui.importing.groupedImportRows
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.ic_move_to_inbox_20
import dev.marzahn.gloriana.ui.resources.tavo_count_failed
import dev.marzahn.gloriana.ui.resources.tavo_import_another
import dev.marzahn.gloriana.ui.resources.tavo_import_done
import dev.marzahn.gloriana.ui.resources.tavo_import_done_none
import dev.marzahn.gloriana.ui.resources.tavo_import_done_with_failures
import dev.marzahn.gloriana.ui.resources.tavo_storage_ran_out_detail
import dev.marzahn.gloriana.ui.resources.tavo_storage_ran_out_headline
import dev.marzahn.gloriana.ui.resources.tavo_timeout_detail
import dev.marzahn.gloriana.ui.resources.tavo_timeout_headline
import org.jetbrains.compose.resources.stringResource

private val TavoResultStrings = ImportResultStrings(
  done = Res.string.tavo_import_done,
  doneWithFailures = Res.string.tavo_import_done_with_failures,
  doneNone = Res.string.tavo_import_done_none,
  failedPlural = Res.plurals.tavo_count_failed,
  timeoutHeadline = Res.plurals.tavo_timeout_headline,
  timeoutDetail = Res.string.tavo_timeout_detail,
  storageHeadline = Res.plurals.tavo_storage_ran_out_headline,
  storageDetail = Res.string.tavo_storage_ran_out_detail,
)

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
  ImportResultView(
    backLabel = stringResource(Res.string.destination_settings),
    sourceName = fileName,
    strings = TavoResultStrings,
    counts = ImportResultCounts(report.imported.size, report.skipped.size, report.failed.size),
    interruption = interruption,
    importAnother = ImportAnotherAction(
      label = stringResource(Res.string.tavo_import_another),
      icon = Res.drawable.ic_move_to_inbox_20,
      onClick = onPickAnother,
    ),
    otherImportRunning = otherImportRunning,
    onBack = onBack,
    rowsFor = { selected -> rowsFor(selected, report) },
    modifier = modifier,
  )
}

@Composable
private fun rowsFor(segment: ImportResultSegment, report: TavoBackupImportReport): List<ImportResultRow> =
  when (segment) {
    ImportResultSegment.Imported -> groupedImportRows(
      report.imported,
      TavoItemKind.entries,
      { it.kind },
      TavoItemKind::label,
    ) { index, item ->
      ImportResultRow.Item(
        key = "imported-${item.kind.name}-$index",
        icon = item.kind.icon,
        title = itemTitle(item.kind, item.name),
        line = importedLine(item)?.let { RowLine.Plain(it) },
      )
    }
    ImportResultSegment.Skipped -> groupedImportRows(
      report.skipped,
      TavoItemKind.entries,
      { it.kind },
      TavoItemKind::label,
    ) { index, item ->
      ImportResultRow.Item(
        key = "skipped-${item.kind.name}-$index",
        icon = item.kind.icon,
        title = itemTitle(item.kind, item.name),
        line = RowLine.Explanation(skippedLine(item)),
      )
    }
    ImportResultSegment.Failed -> groupedImportRows(
      report.failed,
      TavoItemKind.entries,
      { it.kind },
      TavoItemKind::label,
    ) { index, item ->
      ImportResultRow.Item(
        key = "failed-${item.kind.name}-$index",
        icon = item.kind.icon,
        title = itemTitle(item.kind, item.name),
        line = RowLine.Explanation(failedLine(item), LineTone.Danger),
      )
    }
  }
