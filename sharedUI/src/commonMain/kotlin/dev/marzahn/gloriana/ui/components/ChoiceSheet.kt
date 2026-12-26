package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.SheetStyle
import org.jetbrains.compose.resources.stringResource

@Composable
fun GlorianaRadioRow(
  label: String,
  line: String,
  selected: Boolean,
  onSelect: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val type = GlorianaTheme.type.material
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Row(
    modifier
      .fillMaxWidth()
      .selectable(selected, role = Role.RadioButton, onClick = onSelect)
      .padding(vertical = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    GlorianaRadioButton(selected, onClick = null)
    Column(Modifier.weight(1f)) {
      Text(label, style = type.titleMedium, color = colors.text)
      Text(line, style = type.bodyMedium, color = colors.textMuted)
    }
  }
}

@Composable
fun TitledSheet(
  title: String,
  subtitle: String,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val type = GlorianaTheme.type.material
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  GlorianaSheet(onDismiss, modifier) {
    Text(title, style = type.headlineSmall, color = colors.text)
    Text(
      subtitle,
      Modifier.padding(top = spacing.s8, bottom = spacing.s16),
      style = type.bodyMedium,
      color = colors.textMuted,
    )
    content()
    DialogOnlyCancel(onDismiss)
  }
}

@Composable
internal fun DialogOnlyCancel(onCancel: () -> Unit) {
  if (GlorianaTheme.widthClass.sheetStyle == SheetStyle.Dialog) {
    SheetButtons(Modifier.padding(top = GlorianaTheme.spacing.s16)) { buttonModifier ->
      GlorianaButton(stringResource(Res.string.cancel), onCancel, buttonModifier, kind = ButtonKind.Ghost)
    }
  }
}

@Composable
fun <T> SingleChoiceSheet(
  title: String,
  subtitle: String,
  options: List<T>,
  current: T,
  labelOf: @Composable (T) -> String,
  lineOf: @Composable (T) -> String,
  onPick: (T) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  notice: (@Composable () -> Unit)? = null,
) {
  TitledSheet(title, subtitle, onDismiss, modifier) {
    notice?.invoke()
    Column(Modifier.selectableGroup().semantics { contentDescription = title }) {
      options.forEach { option ->
        GlorianaRadioRow(
          label = labelOf(option),
          line = lineOf(option),
          selected = option == current,
          onSelect = { onPick(option) },
        )
      }
    }
  }
}
