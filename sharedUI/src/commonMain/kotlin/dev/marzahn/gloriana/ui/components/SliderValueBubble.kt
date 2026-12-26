package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.withTabularFigures
import kotlin.math.roundToInt

private const val HIDDEN_SCALE = 0.8f

internal const val SLIDER_VALUE_INDICATOR_TAG = "slider-value-indicator"

private data class AboveHandle(private val handleX: Float, private val gap: Int) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ) = IntOffset(
    x = (anchorBounds.left + handleX.roundToInt() - popupContentSize.width / 2)
      .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
    y = (anchorBounds.top - popupContentSize.height - gap).coerceAtLeast(0),
  )
}

@Composable
internal fun SliderValueBubble(visible: Boolean, text: String, handleX: Float) {
  var shownText by remember { mutableStateOf(text) }
  SideEffect { if (visible) shownText = text }
  val reduced = GlorianaTheme.reducedMotion
  val motion = GlorianaTheme.motion
  val transition = updateTransition(visible, label = "slider-bubble")
  val scale by transition.animateFloat(
    transitionSpec = { if (reduced) snap() else motion.spatial.fast.spec() },
    label = "bubble-scale",
  ) { if (it) 1f else HIDDEN_SCALE }
  val alpha by transition.animateFloat(
    transitionSpec = { if (reduced) snap() else motion.fade { fast } },
    label = "bubble-alpha",
  ) { if (it) 1f else 0f }
  if (!transition.currentState && !transition.targetState) return
  val gap = with(LocalDensity.current) { ElizabethTokens.space4.roundToPx() }
  Popup(popupPositionProvider = AboveHandle(handleX, gap), properties = PopupProperties(focusable = false)) {
    Text(
      shownText,
      Modifier
        .testTag(SLIDER_VALUE_INDICATOR_TAG)
        .graphicsLayer(scaleX = scale, scaleY = scale, alpha = alpha)
        .background(GlorianaTheme.colors.inverse, GlorianaTheme.shapes.pill)
        .padding(horizontal = ElizabethTokens.space12, vertical = ElizabethTokens.space4),
      style = GlorianaTheme.type.material.labelLarge.withTabularFigures(),
      color = GlorianaTheme.colors.inverseFg,
      maxLines = 1,
    )
  }
}
