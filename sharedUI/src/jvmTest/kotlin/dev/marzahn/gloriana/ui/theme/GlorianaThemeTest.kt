package dev.marzahn.gloriana.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class GlorianaThemeTest {
  @Test
  fun darkModePicksTheDarkSetForTheLookAndMaterial() = runComposeUiTest {
    lateinit var colors: LookColors
    var materialSurface = Color.Unspecified
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = true) {
        colors = GlorianaTheme.colors
        materialSurface = MaterialTheme.colorScheme.surface
      }
    }
    runOnIdle {
      assertEquals(DarkLookColors, colors)
      assertEquals(DarkLookColors.canvas, materialSurface)
    }
  }

  @Test
  fun suppliedAccentReachesComponentsAndMaterialInBothModes() = runComposeUiTest {
    setContent {
      val defaults = rememberDefaultLookTokens()
      val custom = defaults.copy(
        light = defaults.light.copy(colors = LightLookColors.copy(accent = LightLookColors.text)),
        dark = defaults.dark.copy(colors = DarkLookColors.copy(accent = DarkLookColors.text)),
      )
      for (dark in listOf(false, true)) {
        GlorianaTheme(WidthClass.Compact, tokens = custom, dark = dark) {
          val expected = defaults.forMode(dark).colors.text
          assertEquals(expected, GlorianaTheme.colors.accent)
          assertEquals(expected, MaterialTheme.colorScheme.primary)
        }
      }
    }
  }

  @Test
  fun lightModePicksTheLightSet() = runComposeUiTest {
    lateinit var colors: LookColors
    setContent { GlorianaTheme(WidthClass.Expanded, dark = false) { colors = GlorianaTheme.colors } }
    runOnIdle { assertEquals(LightLookColors, colors) }
  }
}
