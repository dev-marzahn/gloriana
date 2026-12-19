package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.long_field_macro_spoken
import dev.marzahn.gloriana.ui.resources.long_field_macros_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private val RowHeight = 48.dp

@Composable
internal fun MacroPicker(groups: List<MacroGroup>, onInsert: (FieldMacro) -> Unit, onDismiss: () -> Unit) {
  val spacing = GlorianaTheme.spacing
  PickerDialog(onDismiss) { frame ->
    PickerHeader(stringResource(Res.string.long_field_macros_title), frame.exit, onDismiss)
    LazyColumn(
      Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(start = spacing.s8, end = spacing.s8, bottom = spacing.s16),
    ) {
      groups.forEach { group ->
        item(key = group.heading.key) { MacroHeading(stringResource(group.heading)) }
        items(group.macros, key = FieldMacro::written) { macro -> MacroPickerRow(macro) { onInsert(macro) } }
      }
    }
  }
}

@Composable
private fun MacroHeading(text: String) {
  val spacing = GlorianaTheme.spacing
  Text(
    text,
    Modifier.padding(start = spacing.s8, top = spacing.s14, bottom = spacing.s6).semantics { heading() },
    style = GlorianaTheme.type.material.labelMedium,
    color = GlorianaTheme.colors.textSubtle,
  )
}

@Composable
private fun MacroPickerRow(macro: FieldMacro, onClick: () -> Unit) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val meaning = stringResource(macro.meaning)
  val spoken = stringResource(Res.string.long_field_macro_spoken, macro.spokenName(), meaning)
  Column(
    Modifier
      .fillMaxWidth()
      .tappable(GlorianaTheme.shapes.control, onClick = onClick)
      .clearAndSetSemantics { contentDescription = spoken }
      .heightIn(min = RowHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s6),
    horizontalAlignment = Alignment.Start,
  ) {
    Text(macro.written, style = GlorianaTheme.type.code, color = colors.text)
    Text(meaning, style = type.bodySmall, color = colors.textMuted)
  }
}
