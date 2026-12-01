package dev.marzahn.gloriana.ui.contextlog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import dev.marzahn.gloriana.logic.contextlog.ContextLog
import dev.marzahn.gloriana.logic.contextlog.FiredLorebookEntry
import dev.marzahn.gloriana.logic.contextlog.LoggedSection
import dev.marzahn.gloriana.ui.components.Mark
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.PanelRow
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_content_cut
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.resources.log_dropped_line
import dev.marzahn.gloriana.ui.resources.log_dropped_to_fit
import dev.marzahn.gloriana.ui.resources.log_lorebook_entries
import dev.marzahn.gloriana.ui.resources.log_lorebook_entries_line
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LorebookPart(entries: List<FiredLorebookEntry>) {
  if (entries.isEmpty()) return
  Panel(
    Res.drawable.ic_menu_book,
    stringResource(Res.string.log_lorebook_entries),
    entries.map<FiredLorebookEntry, PanelRow> { entry -> { FiredEntryRow(entry) } },
    intro = stringResource(Res.string.log_lorebook_entries_line),
  )
}

@Composable
private fun FiredEntryRow(entry: FiredLorebookEntry) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(entry.name, style = type.bodyLarge.copy(fontWeight = FontWeight.Medium), color = colors.text)
      Text(entry.lorebook, style = type.labelSmall, color = colors.textSubtle)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
      entry.keys.forEach { Mark(it) }
    }
  }
}

@Composable
internal fun DroppedPart(log: ContextLog) {
  if (log.dropped.isEmpty()) return
  Panel(
    Res.drawable.ic_content_cut,
    stringResource(Res.string.log_dropped_to_fit),
    log.dropped.map<LoggedSection, PanelRow> { message -> { DroppedRow(message, log.characterName) } },
    intro = stringResource(Res.string.log_dropped_line),
  )
}

@Composable
private fun DroppedRow(message: LoggedSection, characterName: String) {
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    SpeakerLine(speaker(message, characterName), message.count)
    Text(
      message.text,
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.text,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
