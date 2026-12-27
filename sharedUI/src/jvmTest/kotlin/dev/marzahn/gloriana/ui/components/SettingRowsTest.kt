package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_tune
import dev.marzahn.gloriana.ui.testing.assertSideBySide
import dev.marzahn.gloriana.ui.testing.assertStacked
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals

private const val TITLE = "Streaming"
private const val CONTROL = "control"

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SettingRowsTest {
  @Test
  fun aSwitchRowInAPanelIsOneControlThatEveryTapAndKeyTogglesOnce() =
    runSkikoComposeUiTest(Size(400f, 300f), Density(1f)) {
      var checked by mutableStateOf(false)
      var changes = 0
      setContent {
        InPanel {
          SwitchRow(TITLE, AnnotatedString("Show the reply as it is written"), checked, enabled = true) {
            changes++
            checked = it
          }
        }
      }

      val row = onNode(isToggleable())
      row.assert(hasText(TITLE))
      row.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
      row.assertIsOff()

      row.performTouchInput { down(Offset(1f, 1f)); up() }
      row.assertIsOn()
      row.performTouchInput { down(Offset(right - 1f, bottom - 1f)); up() }
      row.assertIsOff()

      row.requestFocus()
      row.performKeyInput { pressKey(Key.Enter) }
      row.assertIsOn()
      row.performKeyInput { pressKey(Key.Spacebar) }
      row.assertIsOff()
      assertEquals(4, changes)
    }

  @Test
  fun aFocusedRowShowsItsWholeOutlineInsideThePanelsBorder() =
    runSkikoComposeUiTest(Size(400f, 300f), Density(1f)) {
      lateinit var inputModeManager: InputModeManager
      setContent {
        inputModeManager = LocalInputModeManager.current
        InPanel { SwitchRow(TITLE, AnnotatedString("Hint"), checked = false, enabled = true) {} }
      }
      runOnIdle { inputModeManager.requestInputMode(InputMode.Keyboard) }
      val row = onNode(isToggleable())
      row.requestFocus()
      waitForIdle()

      val pixels = row.captureToImage().toPixelMap()
      val outline = (0 until pixels.width).filter { x -> pixels[x, pixels.height / 2].near(DarkLookColors.accent) }
      val focusWidth = ElizabethTokens.focusWidth.value.toInt()
      assertEquals(focusWidth, outline.count { it < pixels.width / 2 }, "outline at the start")
      assertEquals(focusWidth, outline.count { it >= pixels.width / 2 }, "outline at the end")
    }

  @Test
  fun aControlThatLeavesNoRoomForLargeTextGoesUnderIt() {
    controlPlacedAt(fontScale = 1f) { title, control -> assertSideBySide("title" to title, "control" to control) }
    controlPlacedAt(fontScale = 2f) { title, control -> assertStacked("title" to title, "control" to control) }
  }

  private fun controlPlacedAt(
    fontScale: Float,
    check: (DpRect, DpRect) -> Unit,
  ) = runSkikoComposeUiTest(Size(360f, 400f), Density(1f, fontScale)) {
    setContent {
      InPanel {
        SettingRow(TITLE, hint = null, error = null) { Box(Modifier.size(148.dp, 48.dp).testTag(CONTROL)) }
      }
    }
    check(
      onNodeWithText(TITLE).getUnclippedBoundsInRoot(),
      onNodeWithTag(CONTROL).getUnclippedBoundsInRoot(),
    )
  }
}

@Composable
private fun InPanel(row: PanelRow) {
  GlorianaTheme(WidthClass.Compact, dark = true, reducedMotion = true) {
    Box(Modifier.width(360.dp)) { Panel(Res.drawable.ic_tune, "Request", listOf(row)) }
  }
}
