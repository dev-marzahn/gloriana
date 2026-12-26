package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class TonalIconButtonTest {
  private fun colorsMatch(a: Color, b: Color, tolerance: Float = 0.02f): Boolean =
    abs(a.red - b.red) <= tolerance &&
      abs(a.green - b.green) <= tolerance &&
      abs(a.blue - b.blue) <= tolerance &&
      abs(a.alpha - b.alpha) <= tolerance

  private fun assertTonalStatesDistinct(dark: Boolean, colors: LookColors) = runComposeUiTest {
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = dark) {
        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
          GlorianaIconButton(
            Res.drawable.ic_edit,
            contentDescription = "Edit",
            onClick = {},
            size = 32.dp,
            kind = IconButtonKind.Tonal,
          )
        }
      }
    }

    val button = onNode(hasContentDescription("Edit") and hasClickAction())
    fun sampleFill(): Color {
      val pixels = button.captureToImage().toPixelMap()
      return pixels[pixels.width / 2, 3]
    }

    waitForIdle()
    val rest = sampleFill()
    assertTrue(
      colorsMatch(rest, colors.accentContainer),
      "dark=$dark rest=$rest expected accentContainer=${colors.accentContainer}",
    )

    button.performMouseInput { enter(center) }
    mainClock.advanceTimeBy(500)
    val hovered = sampleFill()
    assertFalse(colorsMatch(hovered, colors.surface2), "dark=$dark hovered=$hovered must differ from surface2")
    assertFalse(colorsMatch(hovered, rest), "dark=$dark hovered=$hovered must differ from rest=$rest")

    button.performMouseInput { press() }
    mainClock.advanceTimeBy(500)
    val pressed = sampleFill()
    assertFalse(colorsMatch(pressed, colors.surface2), "dark=$dark pressed=$pressed must differ from surface2")
    assertFalse(colorsMatch(pressed, rest), "dark=$dark pressed=$pressed must differ from rest=$rest")
    assertFalse(
      colorsMatch(pressed, hovered, tolerance = 0.005f),
      "dark=$dark pressed=$pressed must differ from hovered=$hovered",
    )
  }

  @Test
  fun tonalIconButtonHoveredAndPressedFillsDifferFromSurface2AndRestInLightAndDark() {
    assertTonalStatesDistinct(dark = false, colors = LightLookColors)
    assertTonalStatesDistinct(dark = true, colors = DarkLookColors)
  }
}
