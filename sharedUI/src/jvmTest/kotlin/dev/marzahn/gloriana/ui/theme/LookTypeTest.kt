package dev.marzahn.gloriana.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class LookTypeTest {
  private fun Typography.slots(): Map<String, TextStyle> = mapOf(
    "displayLarge" to displayLarge, "displayMedium" to displayMedium, "displaySmall" to displaySmall,
    "headlineLarge" to headlineLarge, "headlineMedium" to headlineMedium, "headlineSmall" to headlineSmall,
    "titleLarge" to titleLarge, "titleMedium" to titleMedium, "titleSmall" to titleSmall,
    "bodyLarge" to bodyLarge, "bodyMedium" to bodyMedium, "bodySmall" to bodySmall,
    "labelLarge" to labelLarge, "labelMedium" to labelMedium, "labelSmall" to labelSmall,
  )

  private fun LookType.allStyles() = material.slots() + mapOf(
    "message" to message, "reading" to reading, "readingSmall" to readingSmall, "code" to code,
  )

  private fun bundledFonts(): LookFonts {
    lateinit var fonts: LookFonts
    runComposeUiTest { setContent { fonts = bundledLookFonts() } }
    return fonts
  }

  @HeavyUi
  @Test
  fun everyStyleAsksForAFaceTheAppBundles() {
    val fonts = bundledFonts()
    WidthClass.entries.forEach { widthClass ->
      lookType(fonts, widthClass).allStyles().forEach { (name, style) ->
        val family = style.fontFamily
        if (name == "code") {
          assertEquals(fonts.mono, family)
        } else {
          assertTrue(family == fonts.display || family == fonts.ui, "$name uses a family that isn't bundled")
        }
        val faces = (family as FontListFontFamily).fonts.map { it.weight to it.style }
        val asked = style.fontWeight to (style.fontStyle ?: FontStyle.Normal)
        assertTrue(asked in faces, "$name asks for $asked, which isn't bundled")
      }
    }
  }

  private val plainFonts = LookFonts(display = FontFamily.Serif, ui = FontFamily.SansSerif, mono = FontFamily.Monospace)

  @Test
  fun headingsAreInTheDisplayFamilyAndTheInterfaceInTheUiFamily() {
    val fonts = plainFonts
    val type = lookType(fonts, WidthClass.Compact)
    val display = setOf(
      "displayLarge", "displayMedium", "displaySmall", "headlineLarge", "headlineMedium", "headlineSmall", "titleLarge",
    )
    type.material.slots().forEach { (name, style) ->
      assertEquals(if (name in display) fonts.display else fonts.ui, style.fontFamily, name)
    }
    assertEquals(fonts.display, type.message.fontFamily)
    assertEquals(fonts.display, type.reading.fontFamily)
  }

  @Test
  fun denseTextIsNeverLargerThanTouchText() {
    val touch = lookType(plainFonts, WidthClass.Compact).material.slots()
    lookType(plainFonts, WidthClass.Expanded).material.slots().forEach { (name, dense) ->
      assertTrue(dense.fontSize.value <= touch.getValue(name).fontSize.value, name)
    }
  }

  @Test
  fun messageTextKeepsOneSizeAtEveryWidth() {
    val messages = WidthClass.entries.map { lookType(plainFonts, it).message }
    assertEquals(1, messages.distinct().size, "$messages")
  }

  private val control = 32.dp
  private val smallerBox = control - 8.dp
  private val largerBox = control + 8.dp

  @Test
  fun aGapOnTouchWidthsCountsTheRoomATouchTargetLeavesAroundTheControl() {
    val slack = (PlatformMinimumTouchTarget - control) / 2
    listOf(WidthClass.Compact, WidthClass.Medium).forEach { widthClass ->
      listOf(0.dp, smallerBox, largerBox).forEach { minBoxSize ->
        widthClass.assertGapCountsSlack(slack, minBoxSize)
      }
    }
  }

  @Test
  fun aGapOnExpandedCountsOnlyTheRoomALargerBoxLeavesAroundTheControl() {
    WidthClass.Expanded.assertGapCountsSlack((largerBox - control) / 2, largerBox)
    WidthClass.Expanded.assertGapCountsSlack(0.dp, smallerBox)
  }

  private fun WidthClass.assertGapCountsSlack(slack: Dp, minBoxSize: Dp) {
    val extra = 4.dp
    assertGap(extra, asked = slack + extra, minBoxSize)
    assertGap(0.dp, asked = slack / 2, minBoxSize)
  }

  private fun WidthClass.assertGap(expected: Dp, asked: Dp, minBoxSize: Dp) =
    assertEquals(expected, gapPast(control, asked, minBoxSize), "$name, box $minBoxSize, asked for $asked")
}
