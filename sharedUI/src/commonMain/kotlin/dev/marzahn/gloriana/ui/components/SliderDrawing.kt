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

internal class TrackGeometry(density: Density, val width: Float, sizes: LookSizes, dense: Boolean) {
  private val grooveHeight = with(density) { (if (dense) sizes.sliderGrooveDense else sizes.sliderGrooveTouch).toPx() }
  private val handleHeight = with(density) { (if (dense) sizes.sliderHandleDense else sizes.sliderHandleTouch).toPx() }
  private val focusOffset = with(density) { ElizabethTokens.focusOffset.toPx() }
  val focusWidth = with(density) { ElizabethTokens.focusWidth.toPx() }
  val focusReach = focusOffset + focusWidth / 2
  val handleGap = with(density) { sizes.sliderHandleGap.toPx() }
  val stopRadius = with(density) { sizes.sliderStop.toPx() } / 2
  val stop = Offset(width - grooveHeight / 2, 0f)
  val outerEnd = CornerRadius(grooveHeight / 2)
  val innerEnd = CornerRadius(with(density) { ElizabethTokens.space2.toPx() })
  private val lowestCentre = with(density) { sizes.sliderHandleWidth.toPx() } / 2 + focusOffset + focusWidth
  private val highestCentre = (width - lowestCentre).coerceAtLeast(lowestCentre)

  fun centreOf(fraction: Float): Float = lowestCentre + fraction * (highestCentre - lowestCentre)

  fun valueAt(x: Float, scale: SliderScale): Double =
    scale.atFraction((x - lowestCentre) / (highestCentre - lowestCentre).coerceAtLeast(1f))

  fun groove(from: Float, to: Float, start: CornerRadius, end: CornerRadius) = RoundRect(
    Rect(from, -grooveHeight / 2, to, grooveHeight / 2),
    topLeft = start,
    topRight = end,
    bottomRight = end,
    bottomLeft = start,
  )

  fun handle(fraction: Float, handleWidth: Float): Rect {
    val centre = centreOf(fraction)
    return Rect(centre - handleWidth / 2, -handleHeight / 2, centre + handleWidth / 2, handleHeight / 2)
  }

  fun unsetFocusRing(): Rect {
    val reach = grooveHeight / 2 + focusReach
    return Rect(focusWidth / 2, -reach, width - focusWidth / 2, reach)
  }
}

internal class TrackColors(val inactive: Color, val active: Color, val muted: Color, val focus: Color) {
  companion object {
    fun of(colors: LookColors, states: LookStates, enabled: Boolean): TrackColors {
      val disabled = colors.text.copy(alpha = states.disabledAlpha)
      return TrackColors(
        inactive = if (enabled) colors.accentContainer else colors.text.copy(alpha = states.disabledContainerAlpha),
        active = if (enabled) colors.accent else disabled,
        muted = if (enabled) colors.textSubtle else disabled,
        focus = colors.accent,
      )
    }
  }
}

internal fun DrawScope.drawUnsetTrack(geometry: TrackGeometry, colors: TrackColors, focused: Boolean) =
  translate(top = center.y) {
    drawSegment(geometry.groove(0f, geometry.width, geometry.outerEnd, geometry.outerEnd), colors.inactive)
    if (focused) drawFocusRing(geometry.unsetFocusRing(), geometry, colors)
  }

internal fun DrawScope.drawTrack(
  geometry: TrackGeometry,
  handle: Rect,
  inRange: Boolean,
  colors: TrackColors,
  focused: Boolean,
) = translate(top = center.y) {
  val activeEnd = handle.left - geometry.handleGap
  if (inRange && activeEnd > 0f) {
    drawSegment(geometry.groove(0f, activeEnd, geometry.outerEnd, geometry.innerEnd), colors.active)
  }
  val inactiveStart = handle.right + geometry.handleGap
  if (inactiveStart < geometry.width) {
    drawSegment(geometry.groove(inactiveStart, geometry.width, geometry.innerEnd, geometry.outerEnd), colors.inactive)
  }
  if (geometry.stop.x - geometry.stopRadius >= inactiveStart) {
    drawCircle(colors.active, geometry.stopRadius, geometry.stop)
  }
  val handleColor = if (inRange) colors.active else colors.muted
  drawRoundRect(handleColor, handle.topLeft, handle.size, CornerRadius(handle.width / 2))
  if (focused) drawFocusRing(handle.inflate(geometry.focusReach), geometry, colors)
}

private fun DrawScope.drawSegment(segment: RoundRect, color: Color) =
  drawPath(Path().apply { addRoundRect(segment) }, color)

private fun DrawScope.drawFocusRing(bounds: Rect, geometry: TrackGeometry, colors: TrackColors) = drawRoundRect(
  colors.focus,
  bounds.topLeft,
  bounds.size,
  CornerRadius(bounds.minDimension / 2),
  Stroke(geometry.focusWidth),
)
