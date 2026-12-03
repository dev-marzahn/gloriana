package dev.marzahn.gloriana.ui.lorebooks

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.FileSaver
import dev.marzahn.gloriana.ui.files.SavedFileType
import dev.marzahn.gloriana.ui.files.exportNote
import dev.marzahn.gloriana.ui.files.proposedFileName
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.export
import dev.marzahn.gloriana.ui.resources.export_again
import dev.marzahn.gloriana.ui.resources.exporting
import dev.marzahn.gloriana.ui.resources.ic_file_save_20
import dev.marzahn.gloriana.ui.resources.save_changes_first
import org.jetbrains.compose.resources.stringResource

fun FileSaver.chooseFor(name: String) = choose(proposedFileName(name, SavedFileType.Json), SavedFileType.Json)

@Composable
fun exportMenuItem(export: ExportState?, hasChanges: Boolean, onExport: () -> Unit): MenuItem = MenuItem(
  stringResource(Res.string.export),
  Res.drawable.ic_file_save_20,
  onClick = onExport,
  enabled = !hasChanges && export !is ExportState.Running,
  detail = if (hasChanges) stringResource(Res.string.save_changes_first) else null,
)

@Composable
fun LorebookExportNote(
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
