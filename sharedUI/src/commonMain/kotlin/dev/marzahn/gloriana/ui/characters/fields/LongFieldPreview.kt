package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
import dev.marzahn.gloriana.ui.components.SkeletonSurface
import dev.marzahn.gloriana.ui.components.focusOnceWindowFocused
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_visibility_20
import dev.marzahn.gloriana.ui.resources.long_field_preview
import dev.marzahn.gloriana.ui.resources.long_field_preview_empty
import dev.marzahn.gloriana.ui.resources.long_field_preview_spoken
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PreviewButton(label: String, text: String) {
  val focus = remember { FocusRequester() }
  val window = LocalWindowInfo.current
  val scope = rememberCoroutineScope()
  var open by remember { mutableStateOf(false) }
  val enabled = text.isNotBlank()
  val spoken = stringResource(Res.string.long_field_preview_spoken, label)
  val empty = stringResource(Res.string.long_field_preview_empty)
  GlorianaTooltip(if (enabled) spoken else empty, singleLine = true) {
    GlorianaButton(
      stringResource(Res.string.long_field_preview),
      { open = true },
      Modifier.focusRequester(focus),
      kind = ButtonKind.Ghost,
      icon = Res.drawable.ic_visibility_20,
      size = ButtonSize.Shortcut,
      enabled = enabled,
      stateDescription = if (enabled) null else empty,
      spokenLabel = spoken,
      labelLines = 1,
    )
  }
  if (open) {
    RenderedPreview(label, text) {
      open = false
      scope.launch { focus.focusOnceWindowFocused(window, keyboard = null) }
    }
  }
}

@Composable
private fun RenderedPreview(label: String, text: String, onClose: () -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val blocks = rememberFieldBlocks(text).value.orEmpty()
  PickerDialog(onClose) { frame ->
    PickerHeader(label, PickerExit.Close, onClose)
    FieldContent(
      blocks,
      when (frame.surface) {
        SkeletonSurface.Canvas -> colors.canvas
        SkeletonSurface.Raised -> colors.raised
      },
      Modifier
        .weight(1f, fill = false)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(start = spacing.s24, end = spacing.s24, bottom = spacing.s24),
    )
  }
}
