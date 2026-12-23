package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.ui.components.FocusWhenAsked
import dev.marzahn.gloriana.ui.components.GlorianaCheckbox
import dev.marzahn.gloriana.ui.components.GlorianaSwitch
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.ReadField
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentWidth
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.components.SettingRow
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.lorebook_entry_default
import dev.marzahn.gloriana.ui.resources.lorebook_entry_no
import dev.marzahn.gloriana.ui.resources.lorebook_entry_not_number
import dev.marzahn.gloriana.ui.resources.lorebook_entry_yes
import dev.marzahn.gloriana.ui.lorebooks.EntryChange
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val NumberWidth = 96.dp
private val NumberWithSuffixWidth = 140.dp
private const val CHECKBOX_COLUMNS_EXPANDED = 2

internal class EntryInput(
  val entryId: Uuid,
  val fields: LorebookEntryFields,
  val numbers: EntryNumbers,
  val enabled: Boolean,
  val edit: (EntryChange) -> Unit,
) {
  fun <V> type(entry: EntryNumber<V>, text: String) {
    val read = entry.number.typed(text)
    if (read is ReadField.Value) edit { entry.field.set(this, read.value) }
  }
}

@Composable
internal fun EntryTextField(
  text: String,
  input: EntryInput,
  withText: LorebookEntryFields.(String) -> LorebookEntryFields,
) {
  GlorianaTextField(
    text,
    { typed -> input.edit { withText(typed) } },
    Modifier.fillMaxWidth(),
    enabled = input.enabled,
  )
}

@Composable
internal fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  SettingRow(
    title,
    AnnotatedString(hint),
    null,
    Modifier.toggleable(
      value = checked,
      interactionSource = null,
      indication = GlorianaIndication(GlorianaTheme.shapes.control),
      role = Role.Switch,
      onValueChange = onChange,
    ),
  ) { GlorianaSwitch(checked, onCheckedChange = null) }
}

internal enum class TriChoice(val value: Boolean?) {
  Default(null),
  Yes(true),
  No(false),
  ;

  companion object {
    fun of(value: Boolean?): TriChoice = entries.first { it.value == value }
  }
}

@Composable
internal fun TriState(label: String, value: Boolean?, onChange: (Boolean?) -> Unit, hint: String? = null) {
  val segments = listOf(
    Segment(TriChoice.Default, stringResource(Res.string.lorebook_entry_default)),
    Segment(TriChoice.Yes, stringResource(Res.string.lorebook_entry_yes)),
    Segment(TriChoice.No, stringResource(Res.string.lorebook_entry_no)),
  )
  LabelledField(label, hint = hint?.let(::AnnotatedString)) {
    SegmentedControl(segments, TriChoice.of(value), { onChange(it.value) }, width = SegmentWidth.Filling)
  }
}

internal class NumberFieldText(
  val label: String,
  val hint: String,
  val placeholder: String? = null,
  val suffix: String? = null,
  val optional: Boolean = false,
)

@Composable
internal fun <V> NumberField(
  text: NumberFieldText,
  entry: EntryNumber<V>,
  input: EntryInput,
  modifier: Modifier = Modifier,
) {
  val number = entry.number
  val error = if (number.showsError) stringResource(Res.string.lorebook_entry_not_number) else null
  FocusWhenAsked(number)
  LabelledField(text.label, modifier, hint = AnnotatedString(text.hint), error = error, optional = text.optional) {
    GlorianaTextField(
      number.text,
      { input.type(entry, it) },
      Modifier.width(if (text.suffix == null) NumberWidth else NumberWithSuffixWidth).focusRequester(number.focus),
      enabled = input.enabled,
      placeholder = text.placeholder,
      error = error,
      suffix = text.suffix,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
  }
}

internal class CheckOption<T>(val value: T, val label: String)

@Composable
internal fun <T> CheckboxRows(
  label: String,
  options: List<CheckOption<T>>,
  checked: Set<T>,
  onChange: (T, Boolean) -> Unit,
  hint: String? = null,
  optional: Boolean = false,
) {
  val columns = if (GlorianaTheme.widthClass == WidthClass.Expanded) CHECKBOX_COLUMNS_EXPANDED else 1
  val rows = options.chunked((options.size + columns - 1) / columns)
  LabelledField(label, hint = hint?.let(::AnnotatedString), optional = optional) {
    Row(Modifier.fillMaxWidth()) {
      rows.forEach { column ->
        Column(Modifier.weight(1f)) {
          column.forEach { option ->
            CheckboxRow(option.label, option.value in checked) { on -> onChange(option.value, on) }
          }
        }
      }
    }
  }
}

@Composable
private fun CheckboxRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  Row(
    Modifier.fillMaxWidth().toggleable(
      value = checked,
      interactionSource = null,
      indication = GlorianaIndication(GlorianaTheme.shapes.control),
      role = Role.Checkbox,
      onValueChange = onChange,
    ),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    GlorianaCheckbox(checked, null)
    Text(label, style = GlorianaTheme.type.material.bodyLarge, color = GlorianaTheme.colors.text)
  }
}
