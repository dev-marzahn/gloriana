package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.LookColors

private val CodeRadius = 4.dp
private val KeyboardEdge = 2.dp
private val UnderlineWidth = 1.dp
private val CodePadding = 2.dp

internal enum class TextDecorationKind { Code, Keyboard, Link }

internal data class TextDecorationSpan(
  val kind: TextDecorationKind,
  val start: Int,
  val end: Int,
)

private class LineBox(
  val left: Float,
  val right: Float,
  val top: Float,
  val bottom: Float,
  val baseline: Float,
)

internal fun DrawScope.drawTextDecorations(
  layout: TextLayoutResult,
  decorations: List<TextDecorationSpan>,
  colors: LookColors,
) {
  decorations.forEach { decoration ->
    val end = decoration.end.coerceAtMost(layout.layoutInput.text.length)
    if (decoration.start >= end) return@forEach
    val firstLine = layout.getLineForOffset(decoration.start)
    val lastLine = layout.getLineForOffset(end - 1)
    for (line in firstLine..lastLine) {
      val box = LineBox(
        left = if (line == firstLine) {
          layout.getHorizontalPosition(decoration.start, true)
        } else {
          layout.getLineLeft(line)
        },
        right = if (line == lastLine) {
          layout.getHorizontalPosition(end, true)
        } else {
          layout.getLineRight(line)
        },
        top = layout.getLineTop(line),
        bottom = layout.getLineBottom(line),
        baseline = layout.getLineBaseline(line),
      )
      drawTextDecoration(decoration.kind, box, colors)
    }
  }
}

private fun DrawScope.drawTextDecoration(kind: TextDecorationKind, box: LineBox, colors: LookColors) {
  if (kind == TextDecorationKind.Link) {
    val y = box.baseline + UnderlineWidth.toPx() * 2
    drawLine(colors.textSubtle, Offset(box.left, y), Offset(box.right, y), strokeWidth = UnderlineWidth.toPx())
    return
  }
  val inset = CodePadding.toPx()
  val topLeft = Offset(box.left, box.top + inset)
  val size = Size((box.right - box.left).coerceAtLeast(0f), (box.bottom - box.top - inset * 2).coerceAtLeast(0f))
  val radius = CornerRadius(CodeRadius.toPx())
  drawRoundRect(colors.surface2, topLeft, size, radius)
  drawRoundRect(colors.borderSubtle, topLeft, size, radius, style = Stroke(UnderlineWidth.toPx()))
  if (kind == TextDecorationKind.Keyboard) {
    val y = topLeft.y + size.height
    val edge = KeyboardEdge.toPx()
    drawLine(colors.borderStrong, Offset(box.left + radius.x, y), Offset(box.right - radius.x, y), strokeWidth = edge)
  }
}
