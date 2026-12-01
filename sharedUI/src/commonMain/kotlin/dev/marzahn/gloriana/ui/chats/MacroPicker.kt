package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.shortcuts.InsertableMacro
import dev.marzahn.gloriana.logic.shortcuts.insertableMacros
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.highlighted
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerMatch
import dev.marzahn.gloriana.ui.picker.PickerOptions
import dev.marzahn.gloriana.ui.picker.PickerText
import dev.marzahn.gloriana.ui.picker.SearchablePickerList
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_data_object_20
import dev.marzahn.gloriana.ui.resources.macro_picker_all
import dev.marzahn.gloriana.ui.resources.macro_picker_no_match
import dev.marzahn.gloriana.ui.resources.macro_picker_search
import dev.marzahn.gloriana.ui.resources.macro_picker_subtitle
import dev.marzahn.gloriana.ui.resources.macro_picker_title
import dev.marzahn.gloriana.ui.resources.picker_in_this_chat
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private val MacroRowHeight = 56.dp

private class MacroChoice(val macro: InsertableMacro, val meaning: String)

private val MacroPickerText = PickerText(
  search = Res.plurals.macro_picker_search,
  currentHeading = Res.string.picker_in_this_chat,
  allHeading = Res.string.macro_picker_all,
  noMatch = Res.string.macro_picker_no_match,
)

@Composable
internal fun MacroPicker(onDismiss: () -> Unit, onPick: (String) -> Unit) {
  val choices = insertableMacros.map { MacroChoice(it, meaningOf(it.meaning)) }
  val options = PickerOptions(
    choices,
    key = { it.macro.name },
    isCurrent = { false },
    name = { it.macro.written },
    line = { it.meaning },
  )
  PickerDialog(onDismiss) { frame ->
    PickerHeader(
      stringResource(Res.string.macro_picker_title),
      frame.exit,
      onDismiss,
      subtitle = stringResource(Res.string.macro_picker_subtitle),
    )
    SearchablePickerList(options, MacroPickerText) { match, _ -> MacroRow(match) { onPick(match.item.macro.written) } }
  }
}

@Composable
private fun MacroRow(match: PickerMatch<MacroChoice>, onPick: () -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val choice = match.item
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(GlorianaTheme.shapes.control, onClick = onPick)
      .heightIn(min = MacroRowHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    RowTile(Res.drawable.ic_data_object_20, ListDensity.Screen)
    Column(Modifier.weight(1f)) {
      Text(
        highlighted(choice.macro.written, match.inName),
        style = type.titleMedium.copy(fontFamily = FontFamily.Monospace),
        color = colors.text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(highlighted(choice.meaning, match.inLine), style = type.bodyMedium, color = colors.textMuted)
    }
  }
}
