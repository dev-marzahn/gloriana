package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.regexscripts.import.RegexZipSkipReason
import dev.marzahn.gloriana.logic.regexscripts.import.SkippedRegexZipEntry
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.FileSaver
import dev.marzahn.gloriana.ui.files.ImportDisabledHint
import dev.marzahn.gloriana.ui.files.SavedFileType
import dev.marzahn.gloriana.ui.files.exportNote
import dev.marzahn.gloriana.ui.files.proposedFileName
import dev.marzahn.gloriana.ui.library.SheetTitle
import dev.marzahn.gloriana.ui.lists.ItemDeleteQuestion
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.create_regex_set
import dev.marzahn.gloriana.ui.resources.create_regex_set_empty
import dev.marzahn.gloriana.ui.resources.create_regex_set_empty_text
import dev.marzahn.gloriana.ui.resources.create_regex_set_import
import dev.marzahn.gloriana.ui.resources.create_regex_set_import_text
import dev.marzahn.gloriana.ui.resources.export
import dev.marzahn.gloriana.ui.resources.export_again
import dev.marzahn.gloriana.ui.resources.exporting
import dev.marzahn.gloriana.ui.resources.ic_add
import dev.marzahn.gloriana.ui.resources.ic_file_save_20
import dev.marzahn.gloriana.ui.resources.ic_folder_zip
import dev.marzahn.gloriana.ui.resources.regex_set_delete_attached
import dev.marzahn.gloriana.ui.resources.regex_set_delete_text
import dev.marzahn.gloriana.ui.resources.regex_set_in_chats
import dev.marzahn.gloriana.ui.resources.regex_set_not_attached
import dev.marzahn.gloriana.ui.resources.regex_set_replacements
import dev.marzahn.gloriana.ui.resources.regex_set_replacements_where
import dev.marzahn.gloriana.ui.resources.regex_zip_failed_detail
import dev.marzahn.gloriana.ui.resources.regex_zip_failed_headline
import dev.marzahn.gloriana.ui.resources.regex_zip_no_scripts_headline
import dev.marzahn.gloriana.ui.resources.regex_zip_none_imported_headline
import dev.marzahn.gloriana.ui.resources.regex_zip_pick_another
import dev.marzahn.gloriana.ui.resources.regex_zip_skipped_damaged
import dev.marzahn.gloriana.ui.resources.regex_zip_skipped_not_a_script
import dev.marzahn.gloriana.ui.resources.regex_zip_skipped_too_large
import dev.marzahn.gloriana.ui.resources.regex_zip_skipped_unsafe
import dev.marzahn.gloriana.ui.resources.regex_zip_storage_detail
import dev.marzahn.gloriana.ui.resources.regex_zip_storage_headline
import dev.marzahn.gloriana.ui.resources.regex_zip_unsafe_headline
import dev.marzahn.gloriana.ui.resources.save_changes_first
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val SheetTileSize = 40.dp

@Composable
internal fun CreateRegexSetSheet(
  onStartEmpty: () -> Unit,
  onImportZip: () -> Unit,
  onDismiss: () -> Unit,
  importDisabled: Boolean,
  modifier: Modifier = Modifier,
) {
  GlorianaSheet(onDismiss, modifier) {
    SheetTitle(stringResource(Res.string.create_regex_set))
    Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
      CreateOptionRow(
        icon = Res.drawable.ic_add,
        title = Res.string.create_regex_set_empty,
        line = Res.string.create_regex_set_empty_text,
        onClick = onStartEmpty,
        enabled = true,
      )
      CreateOptionRow(
        icon = Res.drawable.ic_folder_zip,
        title = Res.string.create_regex_set_import,
        line = Res.string.create_regex_set_import_text,
        onClick = onImportZip,
        enabled = !importDisabled,
      )
      GlorianaButton(
        stringResource(Res.string.cancel),
        onDismiss,
        Modifier.fillMaxWidth().padding(top = GlorianaTheme.spacing.s8),
        kind = ButtonKind.Ghost,
      )
    }
  }
}

@Composable
private fun CreateOptionRow(
  icon: DrawableResource,
  title: StringResource,
  line: StringResource,
  onClick: () -> Unit,
  enabled: Boolean,
) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(shape, enabled = enabled, onClick = onClick)
      .padding(GlorianaTheme.spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12),
  ) {
    Box(Modifier.size(SheetTileSize).background(colors.surface2, shape), contentAlignment = Alignment.Center) {
      Icon(painterResource(icon), null, tint = colors.textMuted.disabledUnless(enabled))
    }
    Column(Modifier.weight(1f)) {
      val type = GlorianaTheme.type.material
      Text(stringResource(title), style = type.titleMedium, color = colors.text.disabledUnless(enabled))
      Text(stringResource(line), style = type.bodyMedium, color = colors.textMuted.disabledUnless(enabled))
      if (!enabled) ImportDisabledHint()
    }
  }
}

@Composable
internal fun RegexImportFailureCard(
  failure: RegexImportFailureNote,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val fileName = failure.fileName
  NoteCard(modifier, onDismiss = onDismiss) {
    when (val kind = failure.kind) {
      RegexImportFailureKind.NoValidScripts ->
        ImportFailureLine(Res.string.regex_zip_no_scripts_headline, fileName, Res.string.regex_zip_pick_another)
      is RegexImportFailureKind.NoneImported -> {
        ImportFailureLine(Res.string.regex_zip_none_imported_headline, fileName)
        skippedFileLines(kind.skippedFiles).forEach { NoteLine(AnnotatedString(it)) }
        NoteLine(AnnotatedString(stringResource(Res.string.regex_zip_pick_another)))
      }
      RegexImportFailureKind.Unsafe ->
        ImportFailureLine(Res.string.regex_zip_unsafe_headline, fileName)
      RegexImportFailureKind.StorageFull ->
        ImportFailureLine(Res.string.regex_zip_storage_headline, fileName, Res.string.regex_zip_storage_detail)
      RegexImportFailureKind.Failed ->
        ImportFailureLine(Res.string.regex_zip_failed_headline, fileName, Res.string.regex_zip_failed_detail)
    }
  }
}

@Composable
private fun ImportFailureLine(headline: StringResource, fileName: String, detail: StringResource? = null) {
  NoteLine(boldThenPlain(stringResource(headline, fileName), detail?.let { stringResource(it) }))
}

private val RegexZipSkipReason.line: PluralStringResource
  get() = when (this) {
    RegexZipSkipReason.NotARegexScript -> Res.plurals.regex_zip_skipped_not_a_script
    RegexZipSkipReason.TooLarge -> Res.plurals.regex_zip_skipped_too_large
    RegexZipSkipReason.Unsafe -> Res.plurals.regex_zip_skipped_unsafe
    RegexZipSkipReason.Damaged -> Res.plurals.regex_zip_skipped_damaged
  }

@Composable
internal fun skippedFileLines(skippedFiles: List<SkippedRegexZipEntry>): List<String> {
  val namesByReason = skippedFiles.groupBy(SkippedRegexZipEntry::reason, SkippedRegexZipEntry::name)
  return RegexZipSkipReason.entries.mapNotNull { reason ->
    namesByReason[reason]?.let { names -> pluralStringResource(reason.line, names.size, names.joinToString(", ")) }
  }
}

@Composable
internal fun RegexSetDeleteQuestion(
  work: ItemWork,
  name: String,
  replacementCount: Int,
  chatCount: Int,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  ItemDeleteQuestion(
    work,
    name,
    lines = {
      listOfNotNull(
        pluralStringResource(Res.plurals.regex_set_delete_text, replacementCount, name, replacementCount),
        if (chatCount > 0) pluralStringResource(Res.plurals.regex_set_delete_attached, chatCount, chatCount) else null,
      )
    },
    onConfirm = onConfirm,
    onDismiss = onDismiss,
  )
}

@Composable
internal fun regexSetListedLine(replacementCount: Int, chatCount: Int): String {
  val count = pluralStringResource(Res.plurals.regex_set_replacements, replacementCount, replacementCount)
  val where = if (chatCount > 0) {
    pluralStringResource(Res.plurals.regex_set_in_chats, chatCount, chatCount)
  } else {
    stringResource(Res.string.regex_set_not_attached)
  }
  return stringResource(Res.string.regex_set_replacements_where, count, where)
}

internal fun FileSaver.chooseZipFor(name: String) =
  choose(proposedFileName(name, SavedFileType.Zip), SavedFileType.Zip)

@Composable
internal fun regexExportMenuItem(export: ExportState?, hasChanges: Boolean, onExport: () -> Unit): MenuItem = MenuItem(
  stringResource(Res.string.export),
  Res.drawable.ic_file_save_20,
  onClick = onExport,
  enabled = !hasChanges && export !is ExportState.Running,
  detail = if (hasChanges) stringResource(Res.string.save_changes_first) else null,
)

@Composable
internal fun RegexSetExportNote(
  export: ExportState?,
  onExportAgain: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  when (export) {
    is ExportState.Running -> RunningLine(stringResource(Res.string.exporting, export.fileName), modifier)
    is ExportState.NotSaved -> exportNote(export)?.let { note ->
      NoteCard(modifier, onDismiss = onDismiss) {
        NoteLine(note)
        GlorianaButton(stringResource(Res.string.export_again), onExportAgain, icon = Res.drawable.ic_file_save_20)
      }
    }
    null -> Unit
  }
}
