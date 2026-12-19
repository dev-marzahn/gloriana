package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

internal const val STREAMING_CURSOR_TAG = "streaming-cursor"
private val CursorWidth = 2.dp
private const val SHOWN_MILLIS = 500
private const val HIDDEN_MILLIS = 500
private const val BLINK_MILLIS = SHOWN_MILLIS + HIDDEN_MILLIS
private const val BLINK_START = 0f
private const val BLINK_END = 1f
private const val SHOWN_UNTIL = SHOWN_MILLIS.toFloat() / BLINK_MILLIS

private val AlwaysShown: () -> Boolean = { true }

@Composable
private fun rememberBlink(): () -> Boolean {
  val phase = rememberInfiniteTransition().animateFloat(
    initialValue = BLINK_START,
    targetValue = BLINK_END,
    animationSpec = infiniteRepeatable(tween(BLINK_MILLIS, easing = LinearEasing), RepeatMode.Restart),
  )
  return remember(phase) { { phase.value < SHOWN_UNTIL } }
}

@Composable
fun StreamingCursor(modifier: Modifier = Modifier) {
  val shown = if (GlorianaTheme.reducedMotion) AlwaysShown else rememberBlink()
  val color = GlorianaTheme.colors.accent
  val height = with(LocalDensity.current) { GlorianaTheme.type.message.lineHeight.toPx().toDp() }
  Box(modifier.size(CursorWidth, height).testTag(STREAMING_CURSOR_TAG).drawBehind { if (shown()) drawRect(color) })
}
