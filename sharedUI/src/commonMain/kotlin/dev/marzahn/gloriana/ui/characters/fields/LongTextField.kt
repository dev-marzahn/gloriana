package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.isEditable
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.setText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.Folding
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LocalFocusPresses
import dev.marzahn.gloriana.ui.components.claimFocusPress
import dev.marzahn.gloriana.ui.components.rememberFormFieldRegistration
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

private const val FOLD_LINES = 8
private const val LEAST_LINES = 3
private val Outline = 1.dp
private val Inside = PaddingValues(horizontal = 12.dp, vertical = 10.dp)

@Composable
fun LongTextField(
  label: String,
  value: String,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  focus: FocusRequester = remember { FocusRequester() },
) {
  var editing by remember { mutableStateOf(false) }
  val registration = rememberFormFieldRegistration(active = enabled && !editing) { editing = true }
  if (editing && enabled) {
    EditedText(value, onValueChange, onLeave = { editing = false }, modifier)
  } else {
    RenderedText(
      label,
      value,
      enabled,
      onValueChange,
      onEdit = { editing = true },
      modifier.then(registration.modifier).claimFocusPress(LocalFocusPresses.current).focusRequester(focus),
    )
  }
}

@Composable
private fun EditedText(
  value: String,
  onValueChange: (String) -> Unit,
  onLeave: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val field = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  GlorianaTextField(
    value,
    onValueChange,
    modifier
      .fillMaxWidth()
      .focusRequester(field)
      .onFocusChanged { state ->
        if (state.isFocused) focused = true else if (focused) onLeave()
      },
    singleLine = false,
    maxLines = Int.MAX_VALUE,
    textStyle = GlorianaTheme.type.reading,
  )
  LaunchedEffect(field) { field.requestFocus() }
}

@Composable
private fun RenderedText(
  label: String,
  value: String,
  enabled: Boolean,
  onValueChange: (String) -> Unit,
  onEdit: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  val reading = GlorianaTheme.type.reading
  val leastHeight = with(LocalDensity.current) { (reading.lineHeight.toPx() * LEAST_LINES).toDp() } +
    Inside.calculateTopPadding() + Inside.calculateBottomPadding()
  val blocks = rememberFieldBlocks(value).value.orEmpty()
  Folding(FOLD_LINES, colors.raised, modifier) {
    Box(
      Modifier
        .fillMaxWidth()
        .heightIn(min = leastHeight)
        .background(colors.raised, shape)
        .border(Outline, colors.borderStrong, shape)
        .onFocusChanged { if (it.isFocused && enabled) onEdit() }
        .focusable(enabled)
        .tappable(shape, role = null, enabled = enabled, onClick = onEdit)
        .clearAndSetSemantics { readAsField(label, value, enabled, onValueChange, onEdit) }
        .padding(Inside),
    ) {
      FieldContent(blocks, colors.raised)
    }
  }
}

private fun SemanticsPropertyReceiver.readAsField(
  label: String,
  value: String,
  enabled: Boolean,
  onValueChange: (String) -> Unit,
  onEdit: () -> Unit,
) {
  contentDescription = label
  editableText = AnnotatedString(value)
  isEditable = enabled
  if (enabled) {
    setText {
      onValueChange(it.text)
      true
    }
    onClick {
      onEdit()
      true
    }
  } else {
    disabled()
  }
}
