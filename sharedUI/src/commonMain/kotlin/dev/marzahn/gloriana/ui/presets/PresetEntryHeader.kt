package dev.marzahn.gloriana.ui.presets

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.placeOf
import dev.marzahn.gloriana.ui.components.DetailHeader
import dev.marzahn.gloriana.ui.components.GlorianaMoreMenu
import dev.marzahn.gloriana.ui.components.PageName
import dev.marzahn.gloriana.ui.components.deleteMenuItem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.entry_of
import dev.marzahn.gloriana.ui.resources.preset_entry_more
import dev.marzahn.gloriana.ui.resources.preset_entry_unnamed
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun EntryMenu(entry: PresetEntry, onIntent: (PresetIntent) -> Unit) {
  if (entry.isDeletable) {
    GlorianaMoreMenu(
      stringResource(Res.string.preset_entry_more),
      listOf(deleteMenuItem { onIntent(PresetIntent.DeleteEntry(entry.id)) }),
    )
  }
}

@Composable
internal fun EntryHeader(page: PresetPageState.Shown, entry: PresetEntry, title: String) {
  val place = page.content.rows.placeOf(entry.id)
  DetailHeader(
    name = PageName.of(title, stringResource(Res.string.preset_entry_unnamed)),
    meta = {
      place?.let {
        Text(
          stringResource(Res.string.entry_of, it.position, it.of, page.displayName()),
          style = GlorianaTheme.type.material.bodyMedium,
          color = GlorianaTheme.colors.textMuted,
        )
      }
    },
  )
}
