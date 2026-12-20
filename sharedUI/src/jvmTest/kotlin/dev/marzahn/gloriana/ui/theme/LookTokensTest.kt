package dev.marzahn.gloriana.ui.theme

import androidx.compose.ui.text.font.FontFamily
import dev.marzahn.elizabeth.ElizabethDark
import dev.marzahn.elizabeth.ElizabethLight
import dev.marzahn.elizabeth.ElizabethScheme
import kotlin.test.Test
import kotlin.test.assertEquals
import dev.marzahn.elizabeth.ElizabethTokens as Tokens

class LookTokensTest {
  private val tokens = defaultLookTokens(LookFonts(FontFamily.Serif, FontFamily.SansSerif, FontFamily.Monospace))

  @Test
  fun releaseSizeRadiusStateAndMotionTokensAreReadableThroughLookTokens() {
    with(tokens.sizes) {
      assertEquals(Tokens.iconStroke, iconStroke)
      assertEquals(Tokens.listRowTouch, listRowTouch)
      assertEquals(Tokens.listRowDense, listRowDense)
      assertEquals(Tokens.listPane, listPane)
      assertEquals(Tokens.avatarTouch, avatarTouch)
      assertEquals(Tokens.avatarDense, avatarDense)
      assertEquals(Tokens.imageTile, imageTile)
      assertEquals(Tokens.switchWidth, switchWidth)
      assertEquals(Tokens.switchHeight, switchHeight)
      assertEquals(Tokens.switchThumbOff, switchThumbOff)
      assertEquals(Tokens.switchThumbOn, switchThumbOn)
      assertEquals(Tokens.switchThumbPressed, switchThumbPressed)
      assertEquals(Tokens.choiceSize, choiceSize)
      assertEquals(Tokens.choiceRadio, choiceRadio)
      assertEquals(Tokens.choiceDot, choiceDot)
      assertEquals(Tokens.sliderGrooveTouch, sliderGrooveTouch)
      assertEquals(Tokens.sliderGrooveDense, sliderGrooveDense)
      assertEquals(Tokens.sliderHandleTouch, sliderHandleTouch)
      assertEquals(Tokens.sliderHandleDense, sliderHandleDense)
      assertEquals(Tokens.sliderHandleWidth, sliderHandleWidth)
      assertEquals(Tokens.sliderHandlePressedWidth, sliderHandlePressedWidth)
      assertEquals(Tokens.sliderHandleGap, sliderHandleGap)
      assertEquals(Tokens.sliderStop, sliderStop)
    }
    assertEquals(Tokens.radiusSmall, tokens.shapes.radiusSmall)
    assertEquals(Tokens.radiusMedium, tokens.shapes.radiusMedium)
    with(tokens.states) {
      assertEquals(Tokens.disabledAlpha, disabledAlpha)
      assertEquals(Tokens.disabledContainerAlpha, disabledContainerAlpha)
      assertEquals(Tokens.stateLayerHover, stateLayerHover)
      assertEquals(Tokens.stateLayerFocus, stateLayerFocus)
      assertEquals(Tokens.stateLayerPressed, stateLayerPressed)
    }
    assertEquals(Tokens.motionSnackbarTimeout, tokens.motion.snackbarTimeout)
  }

  @Test
  fun lightAndDarkSetsExposeTheReleaseColorsAndOverlayShadow() {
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
    assertEquals(Tokens.elevationElev, set.shadows.overlay.elevation)
    assertEquals(scheme.shadowInk, set.shadows.overlay.color)
  }
}
