package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.characters.SizeLimit
import dev.marzahn.gloriana.ui.characters.FailedFile
import dev.marzahn.gloriana.ui.characters.ImportNote
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.files.GatedImportButton
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.bulk_count_files_failed
import dev.marzahn.gloriana.ui.resources.bulk_library_note
import dev.marzahn.gloriana.ui.resources.bulk_import_not_imported
import dev.marzahn.gloriana.ui.resources.bulk_see_result
import dev.marzahn.gloriana.ui.resources.ic_info_20
import dev.marzahn.gloriana.ui.resources.import_choose_again
import dev.marzahn.gloriana.ui.resources.import_choose_another
import dev.marzahn.gloriana.ui.resources.import_choose_others
import dev.marzahn.gloriana.ui.resources.import_count_imported
import dev.marzahn.gloriana.ui.resources.import_count_skipped
import dev.marzahn.gloriana.ui.resources.import_failed_all
import dev.marzahn.gloriana.ui.resources.import_failed_some
import dev.marzahn.gloriana.ui.resources.import_timed_out
import dev.marzahn.gloriana.ui.resources.import_timed_out_text
import dev.marzahn.gloriana.ui.resources.reason_cant_open
import dev.marzahn.gloriana.ui.resources.reason_cant_open_detail
import dev.marzahn.gloriana.ui.resources.reason_damaged_json
import dev.marzahn.gloriana.ui.resources.reason_damaged_no_card
import dev.marzahn.gloriana.ui.resources.reason_damaged_png
import dev.marzahn.gloriana.ui.resources.reason_damaged_zip
import dev.marzahn.gloriana.ui.resources.reason_not_a_card
import dev.marzahn.gloriana.ui.resources.reason_not_a_card_detail
import dev.marzahn.gloriana.ui.resources.reason_not_saved
import dev.marzahn.gloriana.ui.resources.reason_not_saved_detail
import dev.marzahn.gloriana.ui.resources.reason_storage_full
import dev.marzahn.gloriana.ui.resources.reason_storage_full_detail
import dev.marzahn.gloriana.ui.resources.reason_too_large_card
import dev.marzahn.gloriana.ui.resources.reason_too_large_items
import dev.marzahn.gloriana.ui.resources.reason_too_large_unpacked
import dev.marzahn.gloriana.ui.resources.reason_unsafe
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private class FailureWords(val headline: StringResource, val detail: StringResource? = null)

private val DamagedWords = mapOf(
  DamagedAs.Png to Res.string.reason_damaged_png,
  DamagedAs.Json to Res.string.reason_damaged_json,
  DamagedAs.Zip to Res.string.reason_damaged_zip,
  DamagedAs.CharxWithoutCard to Res.string.reason_damaged_no_card,
)

private val TooLargeWords = mapOf(
  SizeLimit.CardJson to Res.string.reason_too_large_card,
  SizeLimit.ZipEntryCount to Res.string.reason_too_large_items,
  SizeLimit.ZipEntrySize to Res.string.reason_too_large_unpacked,
)

private fun ImportFailure.words(): FailureWords = when (this) {
  ImportFailure.CantBeOpened -> FailureWords(Res.string.reason_cant_open, Res.string.reason_cant_open_detail)
  is ImportFailure.Damaged -> FailureWords(DamagedWords.getValue(readAs))
  ImportFailure.NotACharacterCard -> FailureWords(Res.string.reason_not_a_card, Res.string.reason_not_a_card_detail)
  is ImportFailure.TooLarge -> FailureWords(TooLargeWords.getValue(limit))
  ImportFailure.Unsafe -> FailureWords(Res.string.reason_unsafe)
  ImportFailure.StorageFull -> FailureWords(Res.string.reason_storage_full, Res.string.reason_storage_full_detail)
  ImportFailure.CouldNotSave -> FailureWords(Res.string.reason_not_saved, Res.string.reason_not_saved_detail)
}

@Composable
fun failureMessage(failed: FailedFile, headlineBold: Boolean): AnnotatedString {
  val words = failed.reason.words()
  val headline = stringResource(words.headline, failed.name)
  val detail = words.detail?.let { stringResource(it) }
  val plain = listOfNotNull(headline, detail).joinToString(" ")
  return if (headlineBold) boldThenPlain(headline, detail) else AnnotatedString(plain)
}

@Composable
fun ImportNoteCard(
  note: ImportNote,
  onChoose: () -> Unit,
  onDismiss: () -> Unit,
  importDisabled: Boolean,
  modifier: Modifier = Modifier,
) {
  when (note) {
    is ImportNote.Failed -> {
      val single = note.picked == 1
      val failed = note.failures.size
      val headline = when {
        single -> null
        failed == note.picked -> stringResource(Res.string.import_failed_all, note.picked)
        else -> pluralStringResource(Res.plurals.import_failed_some, failed, failed, note.picked)
      }
      val button = if (single) Res.string.import_choose_another else Res.string.import_choose_others
      NoteCard(modifier, onDismiss) {
        headline?.let { NoteLine(boldThenPlain(it, null)) }
        note.failures.forEach { NoteLine(failureMessage(it, headlineBold = single)) }
        GatedImportButton(stringResource(button), onChoose, disabled = importDisabled)
      }
    }
    is ImportNote.TimedOut -> NoteCard(modifier, onDismiss) {
      val headline = pluralStringResource(Res.plurals.import_timed_out, note.notImported, note.notImported, note.picked)
      NoteLine(boldThenPlain(headline, stringResource(Res.string.import_timed_out_text)))
      note.cutOff.forEach { NoteLine(AnnotatedString(it)) }
      note.failures.forEach { NoteLine(failureMessage(it, headlineBold = false)) }
      GatedImportButton(stringResource(Res.string.import_choose_again), onChoose, disabled = importDisabled)
    }
  }
}

@Composable
fun BulkLibraryNoteCard(
  note: BulkLibraryNote,
  onSeeResult: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val buttonLabel = stringResource(Res.string.bulk_see_result)
  when (note) {
    is BulkLibraryNote.Failed -> NoteCard(modifier, onDismiss) {
      NoteLine(AnnotatedString(stringResource(Res.string.bulk_import_not_imported, note.sourceName)))
      GlorianaButton(buttonLabel, onSeeResult, kind = ButtonKind.Secondary)
    }
    is BulkLibraryNote.Completed -> {
      val text = stringResource(
        Res.string.bulk_library_note,
        note.sourceName,
        pluralStringResource(Res.plurals.import_count_imported, note.imported, note.imported),
        pluralStringResource(Res.plurals.import_count_skipped, note.skipped, note.skipped),
        pluralStringResource(Res.plurals.bulk_count_files_failed, note.failed, note.failed),
      )
      if (note.failed > 0) {
        NoteCard(modifier, onDismiss) {
          NoteLine(AnnotatedString(text))
          GlorianaButton(buttonLabel, onSeeResult, kind = ButtonKind.Secondary)
        }
      } else {
        InfoCard(Res.drawable.ic_info_20, modifier, onDismiss = onDismiss) {
          Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
            Text(text, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
            GlorianaButton(buttonLabel, onSeeResult, kind = ButtonKind.Secondary)
          }
        }
      }
    }
  }
}
