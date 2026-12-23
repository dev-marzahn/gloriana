package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import dev.marzahn.gloriana.ui.components.AtLabelEnd
import dev.marzahn.gloriana.ui.components.DockedField
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LocalLongFieldDock
import dev.marzahn.gloriana.ui.components.LongFieldDock
import dev.marzahn.gloriana.ui.components.TextPlacement
import dev.marzahn.gloriana.ui.components.focusOnceWindowFocused
import dev.marzahn.gloriana.ui.components.rememberFieldText
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.launch

private const val LEAST_LINES = 3

@Composable
fun LongTextField(
  label: String,
  value: String,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  focus: FocusRequester = remember { FocusRequester() },
  macros: FieldMacros = FieldMacros.Standard,
) {
  val latestValue by rememberUpdatedState(value)
  val latestChange by rememberUpdatedState(onValueChange)
  val editing = remember { LongFieldEditing(value) }
  val placement = remember { TextPlacement() }
  val dock = LocalLongFieldDock.current
  val window = LocalWindowInfo.current
  val keyboard = LocalSoftwareKeyboardController.current
  val scope = rememberCoroutineScope()
  val docked = remember(placement, macros) {
    DockedField(
      caretIn = { container -> placement.caretIn(container, editing.value.selection.end) },
      bar = if (macros == FieldMacros.None) {
        null
      } else {
        { MacroRow(macros.macros, { latestChange(editing.insert(latestValue, it).text) }, editing::openPicker) }
      },
    )
  }
  DisposableEffect(dock, docked) { onDispose { dock?.undock(docked) } }
  AtLabelEnd { PreviewButton(label, value) }
  GlorianaTextField(
    rememberFieldText(editing.shown(value)) { changed ->
      editing.value = changed
      if (changed.text != value) onValueChange(changed.text)
    },
    modifier
      .fillMaxWidth()
      .semantics { contentDescription = label }
      .focusRequester(focus)
      .onFocusChanged { editing.focusChanged(it.isFocused, value, dock, docked) },
    enabled = enabled,
    singleLine = false,
    minLines = LEAST_LINES,
    maxLines = Int.MAX_VALUE,
    textStyle = GlorianaTheme.type.reading,
    placement = placement,
  )
  if (editing.picking) {
    val returnToField: (FieldMacro?) -> Unit = { macro ->
      editing.closePicker(value, macro)?.let { onValueChange(it.text) }
      scope.launch {
        focus.focusOnceWindowFocused(window, keyboard)
        if (!editing.focused) dock?.undock(docked)
      }
    }
    MacroPicker(macros.groups, onInsert = returnToField, onDismiss = { returnToField(null) })
  }
}

@Stable
private class LongFieldEditing(initial: String) {
  var value by mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
  var focused by mutableStateOf(false)
    private set
  var picking by mutableStateOf(false)
    private set
  private var held: TextRange? = null

  fun shown(text: String): TextFieldValue =
    if (value.text == text) value else TextFieldValue(text, TextRange(text.length))

  fun focusChanged(isFocused: Boolean, text: String, dock: LongFieldDock?, docked: DockedField) {
    if (isFocused == focused) return
    focused = isFocused
    when {
      isFocused -> {
        value = shown(text).copy(selection = held ?: TextRange(text.length))
        held = null
        dock?.dock(docked)
      }
      !picking -> dock?.undock(docked)
    }
  }

  fun insert(text: String, macro: FieldMacro): TextFieldValue = shown(text).inserting(macro).also { value = it }

  fun openPicker() {
    picking = true
  }

  fun closePicker(text: String, macro: FieldMacro?): TextFieldValue? {
    val inserted = macro?.let { insert(text, it) }
    held = if (focused) null else (inserted ?: shown(text)).selection
    picking = false
    return inserted
  }
}
