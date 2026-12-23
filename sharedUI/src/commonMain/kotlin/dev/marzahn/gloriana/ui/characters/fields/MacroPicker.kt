package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.ClearOfEdges
import dev.marzahn.gloriana.ui.components.awaitFocus
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.long_field_macro_spoken
import dev.marzahn.gloriana.ui.resources.long_field_macros_title
import dev.marzahn.gloriana.ui.theme.FocusRingExtent
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private val RowHeight = 48.dp

internal enum class PickerOpening { ByPointer, ByKeyboard }

@Composable
internal fun MacroPicker(
  groups: List<MacroGroup>,
  opening: PickerOpening,
  onInsert: (FieldMacro) -> Unit,
  onDismiss: () -> Unit,
) {
  val rows = remember(groups) { MacroRowsFocus(groups.flatMap(MacroGroup::macros)) }
  PickerDialog(onDismiss) { frame ->
    if (opening == PickerOpening.ByKeyboard) FocusFirstRow(rows)
    PickerHeader(stringResource(Res.string.long_field_macros_title), frame.exit, onDismiss)
    MacroList(groups, rows, onInsert, Modifier.weight(1f))
  }
}

@Composable
private fun FocusFirstRow(rows: MacroRowsFocus) {
  val window = LocalWindowInfo.current
  val inputModes = LocalInputModeManager.current
  LaunchedEffect(rows) {
    window.awaitFocus()
    inputModes.requestInputMode(InputMode.Keyboard)
    rows.focusFirst()
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MacroList(
  groups: List<MacroGroup>,
  rows: MacroRowsFocus,
  onInsert: (FieldMacro) -> Unit,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val ring = with(LocalDensity.current) { FocusRingExtent.toPx() }
  val clearOfEdges = remember(ring) { ClearOfEdges(ring) }
  CompositionLocalProvider(LocalBringIntoViewSpec provides clearOfEdges) {
    Column(
      modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(start = spacing.s8, end = spacing.s8, bottom = spacing.s16),
    ) {
      groups.forEach { group ->
        MacroHeading(stringResource(group.heading))
        group.macros.forEach { macro ->
          MacroPickerRow(macro, { onInsert(macro) }, Modifier.macroRowFocus(rows, macro))
        }
      }
    }
  }
}

private class MacroRowsFocus(private val macros: List<FieldMacro>) {
  private val requesters = macros.map { FocusRequester() }

  fun focusFirst() {
    requesters.first().requestFocus()
  }

  fun requesterOf(macro: FieldMacro): FocusRequester = requesters[macros.indexOf(macro)]

  fun moveFocus(from: FieldMacro, key: Key): Boolean {
    val target = rowReachedBy(key, macros.indexOf(from)) ?: return false
    requesters[target].requestFocus()
    return true
  }

  private fun rowReachedBy(key: Key, from: Int): Int? = when (key) {
    Key.DirectionUp -> (from - 1).coerceAtLeast(0)
    Key.DirectionDown -> (from + 1).coerceAtMost(macros.lastIndex)
    Key.MoveHome -> 0
    Key.MoveEnd -> macros.lastIndex
    else -> null
  }
}

private fun Modifier.macroRowFocus(rows: MacroRowsFocus, macro: FieldMacro): Modifier =
  focusRequester(rows.requesterOf(macro)).onKeyEvent { event ->
    event.type == KeyEventType.KeyDown && rows.moveFocus(macro, event.key)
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
private fun MacroPickerRow(macro: FieldMacro, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val meaning = stringResource(macro.meaning)
  val spoken = stringResource(Res.string.long_field_macro_spoken, macro.spokenName(), meaning)
  Column(
    modifier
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
