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
import dev.marzahn.gloriana.ui.testing.assertColorNear
import dev.marzahn.gloriana.ui.testing.channelDistance
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val LEAST_HOVER_TO_PRESS_CHANGE = 0.005f

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class TonalIconButtonTest {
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
    assertColorNear(colors.accentContainer, rest, "dark=$dark rest")

    button.performMouseInput { enter(center) }
    mainClock.advanceTimeBy(500)
    val hovered = sampleFill()
    assertFalse(hovered.near(colors.surface2), "dark=$dark hovered=$hovered must differ from surface2")
    assertFalse(hovered.near(rest), "dark=$dark hovered=$hovered must differ from rest=$rest")

    button.performMouseInput { press() }
    mainClock.advanceTimeBy(500)
    val pressed = sampleFill()
    assertFalse(pressed.near(colors.surface2), "dark=$dark pressed=$pressed must differ from surface2")
    assertFalse(pressed.near(rest), "dark=$dark pressed=$pressed must differ from rest=$rest")
    assertTrue(
      channelDistance(pressed, hovered) > LEAST_HOVER_TO_PRESS_CHANGE,
      "dark=$dark pressed=$pressed must differ from hovered=$hovered",
    )
  }

  @Test
  fun tonalIconButtonHoveredAndPressedFillsDifferFromSurface2AndRestInLightAndDark() {
    assertTonalStatesDistinct(dark = false, colors = LightLookColors)
    assertTonalStatesDistinct(dark = true, colors = DarkLookColors)
  }
}
