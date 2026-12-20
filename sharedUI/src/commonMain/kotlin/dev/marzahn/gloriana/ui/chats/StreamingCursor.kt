package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.delay
import dev.marzahn.elizabeth.ElizabethTokens as Tokens

internal const val STREAMING_CURSOR_TAG = "streaming-cursor"
private val CursorWidth = 2.dp

private val AlwaysShown: () -> Boolean = { true }

@Composable
private fun rememberBlink(): () -> Boolean {
  var shown by remember { mutableStateOf(true) }
  LaunchedEffect(Unit) {
    while (true) {
      delay(Tokens.motionCursorHalfPeriod)
      shown = !shown
    }
  }
  return remember { { shown } }
}

@Composable
fun StreamingCursor(modifier: Modifier = Modifier) {
  val shown = if (GlorianaTheme.reducedMotion) AlwaysShown else rememberBlink()
  val color = GlorianaTheme.colors.accent
  val height = with(LocalDensity.current) { GlorianaTheme.type.message.lineHeight.toPx().toDp() }
  Box(modifier.size(CursorWidth, height).testTag(STREAMING_CURSOR_TAG).drawBehind { if (shown()) drawRect(color) })
}
