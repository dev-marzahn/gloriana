package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.LookSizes
import dev.marzahn.gloriana.ui.theme.LookStates

internal class TrackGeometry(density: Density, width: Float, sizes: LookSizes, dense: Boolean) {
  private val grooveHeight = with(density) { (if (dense) sizes.sliderGrooveDense else sizes.sliderGrooveTouch).toPx() }
  private val handleHeight = with(density) { (if (dense) sizes.sliderHandleDense else sizes.sliderHandleTouch).toPx() }
  val focusWidth = with(density) { ElizabethTokens.focusWidth.toPx() }
  val focusReach = with(density) { ElizabethTokens.focusOffset.toPx() } + focusWidth / 2
  val handleGap = with(density) { sizes.sliderHandleGap.toPx() }
  val start = with(density) { sizes.sliderHandleWidth.toPx() } / 2
  val end = (width - start).coerceAtLeast(start)
  val stopRadius = with(density) { sizes.sliderStop.toPx() } / 2
  val stop = Offset(end - grooveHeight / 2, 0f)
  val outerEnd = CornerRadius(grooveHeight / 2)
  val innerEnd = CornerRadius(with(density) { ElizabethTokens.space2.toPx() })

  fun centreOf(fraction: Float): Float = start + fraction * (end - start)

  fun valueAt(x: Float, scale: SliderScale): Double =
    scale.atFraction((x - start) / (end - start).coerceAtLeast(1f))

  fun groove(from: Float, to: Float, startCorner: CornerRadius, endCorner: CornerRadius) = RoundRect(
    Rect(from, -grooveHeight / 2, to, grooveHeight / 2),
    topLeft = startCorner,
    topRight = endCorner,
    bottomRight = endCorner,
    bottomLeft = startCorner,
  )

  fun handle(fraction: Float, handleWidth: Float): Rect {
    val centre = centreOf(fraction)
    return Rect(centre - handleWidth / 2, -handleHeight / 2, centre + handleWidth / 2, handleHeight / 2)
  }

  fun unsetFocusRing(): Rect = Rect(start, -grooveHeight / 2, end, grooveHeight / 2).inflate(focusReach)
}

internal class TrackColors(val inactive: Color, val active: Color, val focus: Color) {
  companion object {
    fun of(colors: LookColors, states: LookStates, enabled: Boolean) = TrackColors(
      inactive = if (enabled) colors.accentContainer else colors.text.copy(alpha = states.disabledContainerAlpha),
      active = if (enabled) colors.accent else colors.text.copy(alpha = states.disabledAlpha),
      focus = colors.accent,
    )
  }
}

internal fun DrawScope.drawUnsetTrack(geometry: TrackGeometry, colors: TrackColors, focused: Boolean) =
  translate(top = center.y) {
    drawSegment(geometry.groove(geometry.start, geometry.end, geometry.outerEnd, geometry.outerEnd), colors.inactive)
    drawStop(geometry, colors)
    if (focused) drawFocusRing(geometry.unsetFocusRing(), geometry, colors)
  }

internal fun DrawScope.drawTrack(
  geometry: TrackGeometry,
  handle: Rect,
  colors: TrackColors,
  focused: Boolean,
) = translate(top = center.y) {
  val activeEnd = handle.left - geometry.handleGap
  if (activeEnd > geometry.start) {
    drawSegment(geometry.groove(geometry.start, activeEnd, geometry.outerEnd, geometry.innerEnd), colors.active)
  }
  val inactiveStart = handle.right + geometry.handleGap
  if (inactiveStart < geometry.end) {
    drawSegment(geometry.groove(inactiveStart, geometry.end, geometry.innerEnd, geometry.outerEnd), colors.inactive)
  }
  if (geometry.stop.x - geometry.stopRadius >= inactiveStart) drawStop(geometry, colors)
  drawRoundRect(colors.active, handle.topLeft, handle.size, CornerRadius(handle.width / 2))
  if (focused) drawFocusRing(handle.inflate(geometry.focusReach), geometry, colors)
}

private fun DrawScope.drawStop(geometry: TrackGeometry, colors: TrackColors) =
  drawCircle(colors.active, geometry.stopRadius, geometry.stop)

private fun DrawScope.drawSegment(segment: RoundRect, color: Color) =
  drawPath(Path().apply { addRoundRect(segment) }, color)

private fun DrawScope.drawFocusRing(bounds: Rect, geometry: TrackGeometry, colors: TrackColors) = drawRoundRect(
  colors.focus,
  bounds.topLeft,
  bounds.size,
  CornerRadius(bounds.minDimension / 2),
  Stroke(geometry.focusWidth),
)
