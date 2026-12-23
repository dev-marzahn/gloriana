package dev.marzahn.gloriana.ui.theme

import androidx.compose.ui.text.font.FontFamily
import dev.marzahn.elizabeth.ElizabethDark
import dev.marzahn.elizabeth.ElizabethLight
import dev.marzahn.elizabeth.ElizabethScheme
import kotlin.test.Test
import kotlin.test.assertEquals

class LookTokensTest {
  private val tokens = defaultLookTokens(LookFonts(FontFamily.Serif, FontFamily.SansSerif, FontFamily.Monospace))

  @Test
  fun eachModeTakesItsColorsAndOverlayShadowFromItsOwnScheme() {
    checkSet(tokens.forMode(dark = false), ElizabethLight)
    checkSet(tokens.forMode(dark = true), ElizabethDark)
  }

  private fun checkSet(set: LookSet, scheme: ElizabethScheme) {
    with(set.colors) {
      assertEquals(scheme.successSoft, successSoft)
      assertEquals(scheme.warningSoft, warningSoft)
      assertEquals(scheme.infoSoft, infoSoft)
      assertEquals(scheme.pausedSoft, pausedSoft)
      assertEquals(scheme.danger, danger)
      assertEquals(scheme.onDanger, onDanger)
      assertEquals(scheme.dangerContainer, dangerContainer)
      assertEquals(scheme.onDangerContainer, onDangerContainer)
      assertEquals(scheme.dangerText, dangerText)
      assertEquals(scheme.accentContainer, accentContainer)
      assertEquals(scheme.onAccentContainer, onAccentContainer)
    }
    assertEquals(scheme.shadowInk, set.shadows.overlay.color)
  }
}
