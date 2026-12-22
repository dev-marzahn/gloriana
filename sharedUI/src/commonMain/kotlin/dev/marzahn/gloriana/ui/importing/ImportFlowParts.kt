package dev.marzahn.gloriana.ui.importing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.ui.library.AlreadyInLibrarySheet
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.import_again
import dev.marzahn.gloriana.ui.resources.import_count_imported
import dev.marzahn.gloriana.ui.resources.import_count_skipped
import dev.marzahn.gloriana.ui.resources.import_result_meta
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun <Meta, Kind> RunningImportView(
  running: ImportTaskState.Running<Meta, Kind>,
  copy: RunningImportCopy,
  backgroundRefused: Boolean,
  kindIcon: (Kind) -> DrawableResource,
  kindLabel: (Kind) -> StringResource,
  onBack: () -> Unit,
  onAnswer: (AlreadyInLibraryAnswer) -> Unit,
  modifier: Modifier = Modifier,
) {
  val kinds = running.kinds.map { kind ->
    ImportKindRow(
      icon = kindIcon(kind.kind),
      label = stringResource(kindLabel(kind.kind)),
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
    done = running.progress.done,
    total = running.progress.of,
    kinds = kinds,
    onBack = onBack,
    modifier = modifier,
  )
  running.question?.let { question -> AlreadyInLibrarySheet(question, onAnswer) }
}

internal data class ImportResultStrings(
  val done: StringResource,
  val doneWithFailures: StringResource,
  val doneNone: StringResource,
  val failedPlural: PluralStringResource,
  val timeoutHeadline: PluralStringResource,
  val timeoutDetail: StringResource,
  val storageHeadline: PluralStringResource,
  val storageDetail: StringResource,
)

@Composable
private fun ImportResultStrings.interruptionNote(
  sourceName: String,
  interruption: ImportInterruption,
  onPickAnother: () -> Unit,
): ImportInterruptionNote? = when (interruption) {
  ImportInterruption.None -> null
  is ImportInterruption.BackgroundTimedOut -> ImportInterruptionNote(
    headline = pluralStringResource(timeoutHeadline, interruption.count, interruption.count),
    detail = stringResource(timeoutDetail, sourceName),
    buttonLabel = stringResource(Res.string.import_again),
    onClick = onPickAnother,
  )
  is ImportInterruption.StorageRanOut -> ImportInterruptionNote(
    headline = pluralStringResource(storageHeadline, interruption.count, interruption.count),
    detail = stringResource(storageDetail, sourceName),
    buttonLabel = stringResource(Res.string.import_again),
    onClick = onPickAnother,
  )
}

@Composable
private fun ImportResultStrings.heading(sourceName: String, counts: ImportResultCounts): String {
  val resource = when {
    counts.imported == 0 && counts.skipped == 0 && counts.failed > 0 -> doneNone
    counts.failed > 0 -> doneWithFailures
    else -> done
  }
  return stringResource(resource, sourceName)
}

@Composable
internal fun ImportResultView(
  backLabel: String,
  sourceName: String,
  strings: ImportResultStrings,
  counts: ImportResultCounts,
  interruption: ImportInterruption,
  importAnother: ImportAnotherAction,
  otherImportRunning: Boolean,
  onBack: () -> Unit,
  rowsFor: @Composable (ImportResultSegment) -> List<ImportResultRow>,
  modifier: Modifier = Modifier,
  extraBanner: (@Composable (Modifier) -> Unit)? = null,
) {
  var selected by rememberSaveable(sourceName, counts.imported, counts.skipped, counts.failed) {
    mutableStateOf(counts.initialSegment())
  }
  val meta = stringResource(
    Res.string.import_result_meta,
    sourceName,
    pluralStringResource(Res.plurals.import_count_imported, counts.imported, counts.imported),
    pluralStringResource(Res.plurals.import_count_skipped, counts.skipped, counts.skipped),
    pluralStringResource(strings.failedPlural, counts.failed, counts.failed),
  )
  ImportResultPage(
    backLabel = backLabel,
    heading = strings.heading(sourceName, counts),
    meta = meta,
    counts = counts,
    selected = selected,
    onSelect = { selected = it },
    interruptionNote = strings.interruptionNote(sourceName, interruption, importAnother.onClick),
    importAnother = importAnother,
    otherImportRunning = otherImportRunning,
    rows = rowsFor(selected),
    onBack = onBack,
    modifier = modifier,
    extraBanner = extraBanner,
  )
}

@Composable
internal fun <T, K : Enum<K>> groupedImportRows(
  items: List<T>,
  kinds: List<K>,
  kindOf: (T) -> K,
  labelOf: (K) -> StringResource,
  rowOf: @Composable (Int, T) -> ImportResultRow,
): List<ImportResultRow> {
  val byKind = items.withIndex().groupBy { kindOf(it.value) }
  return buildList {
    for (kind in kinds) {
      val group = byKind[kind] ?: continue
      add(ImportResultRow.Header("group-${kind.name}", stringResource(labelOf(kind)), group.size))
      for ((index, item) in group) {
        add(rowOf(index, item))
      }
    }
  }
}
