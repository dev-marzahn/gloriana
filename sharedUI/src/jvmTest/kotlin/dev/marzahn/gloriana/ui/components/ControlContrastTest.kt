package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.testing.GRAPHIC_CONTRAST
import dev.marzahn.gloriana.ui.testing.assertAtLeast
import dev.marzahn.gloriana.ui.testing.contrastBetween
import dev.marzahn.gloriana.ui.testing.strongestContrastWithCorner
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test

private const val GROUND = "ground"
private const val TRACK = "track"

private enum class Ground(val of: (LookColors) -> Color) {
  Canvas(LookColors::canvas),
  Raised(LookColors::raised),
  Pane(LookColors::pane),
}

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ControlContrastTest {
  private var dark by mutableStateOf(false)
  private var ground by mutableStateOf(Ground.Canvas)

  private fun PixelMap.weakestInactiveTrackContrast(): Float {
    val ground = this[0, 0]
    val middle = height / 2
    return (width / 4 until width * 3 / 4).minOf { x -> contrastBetween(this[x, middle], ground) }
  }

  private fun ComposeUiTest.assertDrawnAgainstEveryGround(
    tag: String,
    contrastOf: (PixelMap) -> Float = { it.strongestContrastWithCorner() },
    control: @Composable () -> Unit,
  ) {
    setContent {
      GlorianaTheme(WidthClass.Compact, dark = dark) {
        Box(Modifier.testTag(GROUND).background(ground.of(GlorianaTheme.colors)).padding(4.dp)) { control() }
      }
    }
    for (mode in listOf(false, true)) {
      for (each in Ground.entries) {
        dark = mode
        ground = each
        waitForIdle()
        val drawn = onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap()
        val name = "${if (mode) "dark" else "light"} $tag on ${each.name}"
        assertAtLeast(name, contrastOf(drawn), GRAPHIC_CONTRAST)
      }
    }
  }

  @Test
  fun anOffSwitchStandsOutFromItsGround() = runComposeUiTest {
    assertDrawnAgainstEveryGround(GROUND) { GlorianaSwitch(checked = false, onCheckedChange = {}) }
  }

  @Test
  fun anUncheckedCheckboxStandsOutFromItsGround() = runComposeUiTest {
    assertDrawnAgainstEveryGround(GROUND) { GlorianaCheckbox(checked = false, onCheckedChange = {}) }
  }

  @Test
  fun anUnselectedRadioStandsOutFromItsGround() = runComposeUiTest {
    assertDrawnAgainstEveryGround(GROUND) { GlorianaRadioButton(selected = false, onClick = {}) }
  }

  @Test
  fun anUnsetSliderTrackStandsOutFromItsGround() = runComposeUiTest {
    assertDrawnAgainstEveryGround(TRACK, { it.weakestInactiveTrackContrast() }) {
      GlorianaSlider(
        name = "Temperature",
        hint = "What it does",
        value = null,
        scale = SliderScale(0.0..2.0, SliderStep.Hundredth),
        rangeText = "0 to 2",
        shown = { it.toString() },
        onChange = {},
        modifier = Modifier.width(320.dp),
        trackModifier = Modifier.testTag(TRACK),
      )
    }
  }
}
