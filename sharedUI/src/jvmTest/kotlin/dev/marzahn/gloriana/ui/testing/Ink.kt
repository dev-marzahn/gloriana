package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.assertTrue

class Ink(val start: Dp, val end: Dp)

private const val INK_CONTRAST = 0.3f

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.inkOf(description: String): Ink = inkOf(hasContentDescription(description))

@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.inkOf(matcher: SemanticsMatcher): Ink {
  val button = onNode(matcher)
  val left = button.fetchSemanticsNode().boundsInRoot.left.roundToInt()
  val pixels = button.captureToImage().toPixelMap()
  val ground = Ground(fill = pixels.commonest(), outside = pixels[0, 0])
  val rows = 0 until pixels.height
  val inked = (0 until pixels.width).filter { x -> rows.any { y -> ground.distanceTo(pixels[x, y]) > INK_CONTRAST } }
  assertTrue(inked.isNotEmpty(), "no ink drawn for ${matcher.description}")
  return with(density) { Ink((left + inked.first()).toDp(), (left + inked.last() + 1).toDp()) }
}

private fun PixelMap.commonest(): Color =
  (0 until width).flatMap { x -> (0 until height).map { y -> this[x, y] } }
    .groupingBy { it }
    .eachCount()
    .maxBy { it.value }
    .key

private class Ground(fill: Color, outside: Color) {
  private val from = fill.channels()
  private val along = outside.channels().zip(from) { o, f -> o - f }

  fun distanceTo(pixel: Color): Float {
    val offset = pixel.channels().zip(from) { p, f -> p - f }
    val length = along.sumOf { it * it.toDouble() }.toFloat()
    val share = if (length == 0f) 0f else (offset.dot(along) / length).coerceIn(0f, 1f)
    return offset.zip(along) { o, a -> abs(o - share * a) }.max()
  }

  private fun List<Float>.dot(other: List<Float>) = zip(other) { a, b -> a * b }.sum()

  private fun Color.channels() = listOf(red * alpha, green * alpha, blue * alpha, alpha)
}

private val PixelTolerance = 1.dp
const val COLOR_TOLERANCE = 0.02f

fun assertOn(expected: Dp, actual: Dp, what: String) {
  assertTrue(abs((actual - expected).value) <= PixelTolerance.value, "$what at $actual, expected $expected")
}

fun pixelsMatch(first: PixelMap, second: PixelMap): Boolean =
  first.width == second.width && first.height == second.height &&
    (0 until first.width).all { x -> (0 until first.height).all { y -> first[x, y] == second[x, y] } }

fun channelDistance(a: Color, b: Color): Float =
  maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))

fun Color.near(other: Color, tolerance: Float = COLOR_TOLERANCE): Boolean =
  channelDistance(this, other) <= tolerance

fun Color.nearWithAlpha(other: Color): Boolean = near(other) && abs(alpha - other.alpha) <= COLOR_TOLERANCE

fun assertColorNear(expected: Color, actual: Color, label: String = "", tolerance: Float = COLOR_TOLERANCE) {
  assertTrue(actual.near(expected, tolerance), "$label expected=$expected actual=$actual")
}

fun ImageBitmap.assertPixelNear(
  x: Int,
  y: Int,
  expected: Color,
  label: String,
  tolerance: Float = COLOR_TOLERANCE,
) {
  assertTrue(x in 0 until width && y in 0 until height, "$label outside image ($x, $y) in ${width}x$height")
  val actual = toPixelMap()[x, y]
  assertColorNear(expected, actual, "$label at ($x, $y):", tolerance)
}

fun PixelMap.containsNear(target: Color, tolerance: Float = COLOR_TOLERANCE): Boolean =
  (0 until width).any { x -> (0 until height).any { y -> this[x, y].near(target, tolerance) } }

fun PixelMap.hasInkInXRange(columns: IntRange): Boolean {
  val ground = Ground(fill = commonest(), outside = this[0, 0])
  val rows = 0 until height
  return columns.any { x -> rows.any { y -> ground.distanceTo(this[x, y]) > INK_CONTRAST } }
}
