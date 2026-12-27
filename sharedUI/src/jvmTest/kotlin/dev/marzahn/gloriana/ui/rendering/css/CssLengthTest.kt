package dev.marzahn.gloriana.ui.rendering.css

import androidx.compose.ui.unit.dp
import io.kotest.property.Arb
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.of
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val HOSTILE_REPEATS = 100_000

private val Basis = CssLengthBasis(
  fontSize = 20.dp,
  rootFontSize = 16.dp,
  percentOf = 300.dp,
  messageWidth = 400.dp,
  screenHeight = 800.dp,
)

private val ChromiumPixels = mapOf(
  "12px" to 12f,
  "-5px" to -5f,
  "+.5em" to 10f,
  "1.5rem" to 24f,
  "50%" to 150f,
  "10vh" to 80f,
  "25vw" to 100f,
  "0" to 0f,
  "1e2px" to 100f,
  "calc(100% - 2em)" to 260f,
  "calc(1px + 2px * 3)" to 7f,
  "calc((1px + 2px) * 3)" to 9f,
  "calc(10px - -4px)" to 14f,
  "calc(100%/4)" to 75f,
  "calc(2 * (1em + min(10px, 5%)) - 1rem)" to 44f,
  "min(50%, 200px, 10em)" to 150f,
  "max(10vh, 3em)" to 80f,
  "clamp(1rem, 5vw, 3rem)" to 20f,
  "clamp(50px, 10px, 20px)" to 50f,
  "clamp(10px, 50%, max(20px, calc(10vw + 1em)))" to 60f,
  "calc(min(2, 3) * 10px)" to 20f,
  "calc(-1 * max(1em, 2rem))" to -32f,
  "calc(10px * max(1, 2, 3) / 4)" to 7.5f,
  "CALC( 1PX + ( 1EM ) )" to 21f,
  "calc(99999999px * 10)" to 33_554_432f,
)

private val Broken = listOf(
  "",
  "5",
  "auto",
  "5pt",
  "1.px",
  "- 5px",
  "12 px",
  "1px 2px",
  "(1px)",
  "calc()",
  "calc(1px",
  "calc(1px))",
  "calc(1px+2px)",
  "calc(1px +2px)",
  "calc(1px + 2)",
  "calc(1px + + 2px)",
  "calc(1px * 2px)",
  "calc(2 / 1px)",
  "calc(1px / 0)",
  "calc(1px, 2px)",
  "calc(0)",
  "calc (1px)",
  "-calc(1px)",
  "min()",
  "min(1px,)",
  "min(0, 5px)",
  "max(1px 2px)",
  "clamp(1px, 2px)",
  "clamp(1px, 2px, 3px, 4px)",
  "5calc(1px)",
  "7pt(1px)",
  "calc(1px + 2pt(3px))",
)

private val Pieces = listOf(
  " + 1e999px",
  " - 1e999px",
  " * 1e999",
  " * 0",
  " / 0",
  " / 1e999",
  " + min(50%, 3em)",
  " + clamp(1px, ",
  "max(",
  "(",
  ")",
  ",",
  "2",
  ".",
  "e",
  "٣px",
)

class CssLengthTest {
  @Test
  fun `a length has the size Chromium gives it`() {
    ChromiumPixels.forEach { (value, pixels) ->
      assertEquals(pixels.dp, assertNotNull(CssLength.parse(value), value).toDp(Basis), value)
    }
  }

  @Test
  fun `a broken length is not understood`() {
    Broken.forEach { value -> assertNull(CssLength.parse(value), value) }
  }

  @Test
  fun `nesting without end is not understood and a long calculation still has its size`() {
    assertNull(CssLength.parse("calc" + "(".repeat(HOSTILE_REPEATS) + "1px" + ")".repeat(HOSTILE_REPEATS)))
    assertNull(CssLength.parse("calc(".repeat(HOSTILE_REPEATS)))

    val product = "calc(1em" + " * 1".repeat(HOSTILE_REPEATS) + ")"
    val sum = "calc(0px" + " + 1px".repeat(HOSTILE_REPEATS) + ")"
    assertEquals(Basis.fontSize, CssLength.parse(product)?.toDp(Basis))
    assertEquals(HOSTILE_REPEATS.dp, CssLength.parse(sum)?.toDp(Basis))
  }

  @Test
  fun `no mix of pieces throws or gives a size that is not a number`() = runTest {
    checkAll(Arb.list(Arb.of(Pieces), 0..8)) { parts ->
      val size = CssLength.parse(parts.joinToString("", prefix = "calc(1px", postfix = ")"))?.toDp(Basis)
      assertFalse(size != null && size.value.isNaN(), parts.toString())
    }
  }
}
