package dev.marzahn.gloriana.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlorianaTooltip(
  text: String,
  modifier: Modifier = Modifier,
  side: TooltipSide = TooltipSide.Below,
  singleLine: Boolean = false,
  content: @Composable () -> Unit,
) {
  val anchor = when (side) {
    TooltipSide.Below -> TooltipAnchorPosition.Below
    TooltipSide.End -> TooltipAnchorPosition.End
  }
  val state = rememberTooltipState()
  TooltipBox(
    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(anchor),
    tooltip = {
      PlainTooltip(containerColor = GlorianaTheme.colors.inverse, contentColor = GlorianaTheme.colors.inverseFg) {
        if (singleLine) Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) else Text(text)
      }
    },
    state = state,
    modifier = modifier.dismissOnShortTap(state),
    focusable = false,
    content = content,
  )
}

@OptIn(ExperimentalMaterial3Api::class)
private fun Modifier.dismissOnShortTap(state: TooltipState): Modifier = pointerInput(state) {
  awaitPointerEventScope {
    var downAt = 0L
    while (true) {
      val event = awaitPointerEvent(PointerEventPass.Final)
      when (event.type) {
        PointerEventType.Press -> downAt = event.changes.firstOrNull()?.uptimeMillis ?: 0L
        PointerEventType.Release -> {
          val upAt = event.changes.firstOrNull()?.uptimeMillis ?: downAt
          if (upAt - downAt < viewConfiguration.longPressTimeoutMillis && state.isVisible) {
            state.dismiss()
            state.onDispose()
          }
        }
      }
    }
  }
}

enum class TooltipSide { Below, End }
