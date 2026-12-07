package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.LookColors
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val WarningIconCentre = 10.dp
private const val COLOR_TOLERANCE = 0.03f

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.assertWarningBox(detail: String, colors: LookColors) {
  val line = onAllNodes(hasText(detail, substring = true), useUnmergedTree = true).onFirst().fetchSemanticsNode()
  val spans = layoutOf(line).layoutInput.text.spanStyles.map { it.item.color }
  assertTrue(colors.text in spans, "the headline of \"$detail\" is not in text")
  assertTrue(colors.textMuted in spans, "the detail of \"$detail\" is not in text-muted")

  val pixels = onRoot().captureToImage().toPixelMap()
  val y = (line.boundsInRoot.top + with(density) { WarningIconCentre.toPx() }).roundToInt()
  val beside = (0 until line.boundsInRoot.left.roundToInt()).map { x -> pixels[x, y] }
  mapOf("surface-2" to colors.surface2, "danger-border" to colors.dangerBorder, "danger-text" to colors.dangerText)
    .forEach { (role, color) -> assertTrue(beside.any { it.near(color) }, "no $role beside \"$detail\"") }
  assertFalse(beside.any { it.near(colors.dangerSoft) }, "danger-soft fill beside \"$detail\"")
}

private fun layoutOf(node: SemanticsNode): TextLayoutResult {
  val layouts = mutableListOf<TextLayoutResult>()
  node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
  return layouts.single()
}

private fun Color.near(other: Color): Boolean =
  abs(red - other.red) <= COLOR_TOLERANCE &&
    abs(green - other.green) <= COLOR_TOLERANCE &&
    abs(blue - other.blue) <= COLOR_TOLERANCE
