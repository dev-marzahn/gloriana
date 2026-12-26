package dev.marzahn.gloriana.ui.theme

import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

private const val FRAME_NANOS = 16_000_000L
private const val SETTLE_FRAMES = 60

@OptIn(ExperimentalCoroutinesApi::class)
class InteractionAlphasTest {
  private val tokens = defaultLookTokens(LookFonts(FontFamily.Default, FontFamily.Default, FontFamily.Monospace))
  private val press = PressInteraction.Press(Offset.Zero)

  private fun layerAfterQuickTap(end: Interaction, vararg before: Interaction): Float {
    val look = Look(tokens, dark = false, WidthClass.Compact, reducedMotion = false)
    val alphas = InteractionAlphas(GlorianaIndication.Feedback.Standard, { look }, { true })
    runTest {
      val source = MutableInteractionSource()
      val frames = BroadcastFrameClock()
      fun settle() = repeat(SETTLE_FRAMES) { frame ->
        runCurrent()
        frames.sendFrame(frame * FRAME_NANOS)
      }
      alphas.followIn(backgroundScope + frames, source)
      runCurrent()
      before.forEach { source.emit(it) }
      settle()
      source.emit(press)
      source.emit(end)
      settle()
    }
    return alphas.layer
  }

  @Test
  fun `a tap released or cancelled before its first frame leaves no pressed layer`() {
    assertEquals(0f, layerAfterQuickTap(PressInteraction.Release(press)))
    assertEquals(0f, layerAfterQuickTap(PressInteraction.Cancel(press)))
  }

  @Test
  fun `a tap released before its first frame goes back to the hover or focus layer`() {
    val release = PressInteraction.Release(press)
    assertEquals(tokens.states.stateLayerHover, layerAfterQuickTap(release, HoverInteraction.Enter()))
    assertEquals(tokens.states.stateLayerFocus, layerAfterQuickTap(release, FocusInteraction.Focus()))
  }
}
