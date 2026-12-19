package dev.marzahn.gloriana.detekt

import dev.detekt.api.Config
import dev.detekt.api.Rule
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals

class DesignTokenRulesTest {
  private fun Rule.found(body: String): List<String> =
    lint("fun screen() {\n$body\n}", compile = false).map { it.entity.ktElement.text }

  private fun Rule.assertFound(code: String) = assertEquals(listOf(code), found(code))

  private fun Rule.assertPasses(code: String) = assertEquals(emptyList(), found(code))

  private val color = RawColor(Config.empty)
  private val fontSize = RawFontSize(Config.empty)
  private val duration = RawAnimationDuration(Config.empty)

  @Test
  fun failsAHexColour() = color.assertFound("Color(0xFF6D28D9)")

  @Test
  fun failsAColourFromChannels() = color.assertFound("Color(0.4f, 0.2f, 0.8f, alpha = 1f)")

  @Test
  fun failsAFullyQualifiedHexColour() =
    assertEquals(listOf("Color(0x80000000)"), color.found("androidx.compose.ui.graphics.Color(0x80000000)"))

  @Test
  fun failsANamedHue() = color.assertFound("Color.Red")

  @Test
  fun failsAColourInAColourSpace() = color.assertFound("Color(0.4f, 0.2f, 0.8f, 1f, ColorSpaces.DisplayP3)")

  @Test
  fun failsAnHsvColour() = color.assertFound("Color.hsv(270f, 0.5f, 0.6f)")

  @Test
  fun failsAFullyQualifiedHslColour() = color.assertFound("androidx.compose.ui.graphics.Color.hsl(270f, 0.5f, 0.6f)")

  @Test
  fun passesAnHsvColourFromValues() = color.assertPasses("Color.hsv(hue, 0.5f, 0.6f)")

  @Test
  fun passesAColourBuiltFromAValue()= color.assertPasses("Color(css.argb)")

  @Test
  fun passesBlackAndWhiteMasks() = color.assertPasses("listOf(Color.Black, Color.White, Color.Transparent)")

  @Test
  fun passesAColourMethodOnAReceiver() = color.assertPasses("palette.Color(0xFF6D28D9)")

  @Test
  fun failsARawSpSize() = fontSize.assertFound("16.sp")

  @Test
  fun failsAFractionalSpSize() = fontSize.assertFound("0.5f.sp")

  @Test
  fun failsATextUnitInSp() = fontSize.assertFound("TextUnit(14f, TextUnitType.Sp)")

  @Test
  fun failsATextUnitInSpWithNamedArgumentsOutOfOrder() =
    fontSize.assertFound("TextUnit(type = TextUnitType.Sp, value = 14f)")

  @Test
  fun passesATextUnitInEm() = fontSize.assertPasses("TextUnit(type = TextUnitType.Em, value = 0.8f)")

  @Test
  fun passesAnSpSizeDerivedFromALayoutValue() = fontSize.assertPasses("side.value.sp")

  @Test
  fun passesAnEmScale() = fontSize.assertPasses("SpanStyle(fontSize = 0.8.em)")

  @Test
  fun failsATween() = duration.assertFound("tween(200)")

  @Test
  fun failsATweenOfANamedDuration() = duration.assertFound("tween(FADE_MILLIS, easing = LinearEasing)")

  @Test
  fun failsKeyframes() = duration.assertFound("keyframes { durationMillis = 300 }")

  @Test
  fun failsADelayedSnap() = duration.assertFound("snap(100)")

  @Test
  fun passesAnInstantSnap() = duration.assertPasses("snap()")

  @Test
  fun passesASnapMethodOnAReceiver() = duration.assertPasses("headerState.snap(motion, reducedMotion)")

  @Test
  fun passesASpring() = duration.assertPasses("GlorianaTheme.motion.spatial.fast.spec()")

  @Test
  fun passesATimer() = duration.assertPasses("delay(400.milliseconds)")
}
