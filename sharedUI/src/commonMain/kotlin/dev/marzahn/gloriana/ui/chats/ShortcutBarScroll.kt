package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

private val WheelStep = 64.dp
internal val EdgeFadeWidth = 32.dp

@OptIn(ExperimentalFoundationApi::class)
internal class ClearOfEdgeFades(private val fadeWidth: Float) : BringIntoViewSpec {
  override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
    val leading = offset - fadeWidth
    val trailingPastEnd = offset + size + fadeWidth - containerSize
    val widerThanClearArea = size + 2 * fadeWidth > containerSize
    return when {
      leading >= 0f && trailingPastEnd <= 0f -> 0f
      leading < 0f || widerThanClearArea -> leading
      else -> trailingPastEnd
    }
  }
}

internal fun Modifier.fadingEdges(width: Dp, startFade: () -> Float, endFade: () -> Float): Modifier =
  graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
      drawContent()
      val fade = width.toPx()
      val (leftFade, rightFade) = when (layoutDirection) {
        LayoutDirection.Ltr -> startFade() to endFade()
        LayoutDirection.Rtl -> endFade() to startFade()
      }
      fadeOutTowards(rimX = 0f, innerX = fade, amount = leftFade)
      fadeOutTowards(rimX = size.width, innerX = size.width - fade, amount = rightFade)
    }

private fun DrawScope.fadeOutTowards(rimX: Float, innerX: Float, amount: Float) {
  if (amount <= 0f) return
  drawRect(
    Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - amount), Color.Black), startX = rimX, endX = innerX),
    topLeft = Offset(minOf(rimX, innerX), 0f),
    size = Size(abs(innerX - rimX), size.height),
    blendMode = BlendMode.DstIn,
  )
}

internal fun Modifier.wheelScrollsSideways(scroll: ScrollState): Modifier = pointerInput(scroll) {
  val step = WheelStep.toPx()
  awaitPointerEventScope {
    while (true) {
      awaitPointerEvent().plainVerticalWheel()?.let { change ->
        scroll.dispatchRawDelta(change.scrollDelta.y * step)
        change.consume()
      }
    }
  }
}

private fun PointerEvent.plainVerticalWheel(): PointerInputChange? =
  changes.firstOrNull()?.takeIf { change ->
    type == PointerEventType.Scroll && !change.isConsumed &&
      change.scrollDelta.x == 0f && change.scrollDelta.y != 0f
  }
