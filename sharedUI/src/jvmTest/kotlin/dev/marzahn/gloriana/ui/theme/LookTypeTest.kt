package dev.marzahn.gloriana.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.logic.testing.HeavyUi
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

  private fun LookType.allStyles() = material.slots() + mapOf("message" to message, "reading" to reading)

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
        assertTrue(family == fonts.display || family == fonts.ui, "$name uses a family that isn't bundled")
        val faces = (family as FontListFontFamily).fonts.map { it.weight to it.style }
        val asked = style.fontWeight to (style.fontStyle ?: FontStyle.Normal)
        assertTrue(asked in faces, "$name asks for $asked, which isn't bundled")
      }
    }
  }

  private val plainFonts = LookFonts(display = FontFamily.Serif, ui = FontFamily.SansSerif)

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
  fun phoneWidthsUsePhoneSizesAndExpandedTheDenserOnes() {
    val fonts = plainFonts
    listOf(WidthClass.Compact, WidthClass.Medium).forEach { widthClass ->
      val type = lookType(fonts, widthClass).material
      assertEquals(16.sp, type.bodyLarge.fontSize)
      assertEquals(14.sp, type.bodyMedium.fontSize)
      assertEquals(12.sp, type.bodySmall.fontSize)
    }
    val expanded = lookType(fonts, WidthClass.Expanded).material
    assertEquals(13.sp, expanded.bodyLarge.fontSize)
    assertEquals(12.sp, expanded.bodyMedium.fontSize)
    assertEquals(11.sp, expanded.bodySmall.fontSize)
    assertEquals(30.sp, expanded.headlineLarge.fontSize)
  }

  @Test
  fun messageTextIs15SpWith24SpLineHeightAtEveryWidth() {
    val fonts = plainFonts
    WidthClass.entries.forEach { widthClass ->
      val message = lookType(fonts, widthClass).message
      assertEquals(fonts.display, message.fontFamily, widthClass.name)
      assertEquals(15.sp, message.fontSize, widthClass.name)
      assertEquals(24.sp, message.lineHeight, widthClass.name)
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
