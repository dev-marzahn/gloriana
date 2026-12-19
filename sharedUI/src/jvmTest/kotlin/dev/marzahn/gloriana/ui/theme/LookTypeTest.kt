package dev.marzahn.gloriana.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import dev.marzahn.elizabeth.ElizabethTokens as Tokens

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
    WidthClass.entries.forEach { widthClass ->
      val message = lookType(plainFonts, widthClass).message
      assertEquals(plainFonts.display, message.fontFamily, widthClass.name)
      assertEquals(Tokens.typeMessageTouchSize, message.fontSize, widthClass.name)
      assertEquals(Tokens.typeMessageTouchLineHeight, message.lineHeight, widthClass.name)
    }
  }

  @Test
  fun gapPastAccountsForTouchTargetSlackOnTouchWidths() {
    listOf(WidthClass.Compact, WidthClass.Medium).forEach { widthClass ->
      assertEquals(0.dp, widthClass.gapPast(32.dp, 8.dp), widthClass.name)
      assertEquals(4.dp, widthClass.gapPast(32.dp, 12.dp), widthClass.name)
    }
    assertEquals(8.dp, WidthClass.Expanded.gapPast(32.dp, 8.dp))
    assertEquals(12.dp, WidthClass.Expanded.gapPast(32.dp, 12.dp))
  }

  @Test
  fun gapPastAccountsForBoxMinimumWhenLargerThanControlAndTouchTarget() {
    listOf(WidthClass.Compact, WidthClass.Medium).forEach { widthClass ->
      assertEquals(0.dp, widthClass.gapPast(32.dp, 8.dp, minBoxSize = 40.dp), widthClass.name)
      assertEquals(4.dp, widthClass.gapPast(32.dp, 12.dp, minBoxSize = 40.dp), widthClass.name)
    }
    assertEquals(4.dp, WidthClass.Expanded.gapPast(32.dp, 8.dp, minBoxSize = 40.dp))
    assertEquals(0.dp, WidthClass.Expanded.gapPast(32.dp, 4.dp, minBoxSize = 40.dp))
    assertEquals(8.dp, WidthClass.Expanded.gapPast(32.dp, 8.dp, minBoxSize = 24.dp))
  }
}
