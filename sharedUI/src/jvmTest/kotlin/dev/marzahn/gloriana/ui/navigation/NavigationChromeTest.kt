package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.ui.testing.assertPixelNear
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.FocusRingCenterOffset
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.roundToInt
import kotlin.test.Test

private const val CHROME_TAG = "navigation-chrome"
private val BarWidth = 360.dp
private val RailHeight = 480.dp

private val TabMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.assertAllDestinationsDrawWholeFocusOutline(
  focusManager: FocusManager,
  inputModeManager: InputModeManager,
  expectedAccent: Color,
  surfaceLabel: String,
) {
  val offsetPx = with(density) { FocusRingCenterOffset.toPx() }
  Destination.entries.forEachIndexed { index, destination ->
    runOnIdle {
      focusManager.clearFocus(force = true)
      inputModeManager.requestInputMode(InputMode.Keyboard)
    }
    val node = onAllNodes(TabMatcher)[index]
    node.requestFocus()
    waitForIdle()
    val bounds = node.fetchSemanticsNode().boundsInRoot
    val centerX = ((bounds.left + bounds.right) / 2f).roundToInt()
    val centerY = ((bounds.top + bounds.bottom) / 2f).roundToInt()
    val image = onNodeWithTag(CHROME_TAG).captureToImage()
    val prefix = "$surfaceLabel ${destination.name}"
    image.assertPixelNear(centerX, (bounds.top - offsetPx).roundToInt(), expectedAccent, "$prefix top edge")
    image.assertPixelNear(centerX, (bounds.bottom + offsetPx).roundToInt(), expectedAccent, "$prefix bottom edge")
    image.assertPixelNear((bounds.left - offsetPx).roundToInt(), centerY, expectedAccent, "$prefix left edge")
    image.assertPixelNear((bounds.right + offsetPx).roundToInt(), centerY, expectedAccent, "$prefix right edge")
  }
}

@OptIn(ExperimentalTestApi::class)
private fun assertChromeDrawsWholeFocusOutlines(
  widthClass: WidthClass,
  dark: Boolean,
  boxModifier: Modifier,
  surfaceLabel: String,
  content: @Composable () -> Unit,
) = runComposeUiTest {
  lateinit var focusManager: FocusManager
  lateinit var inputModeManager: InputModeManager
  setContent {
    focusManager = LocalFocusManager.current
    inputModeManager = LocalInputModeManager.current
    GlorianaTheme(widthClass, dark = dark, reducedMotion = true) {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(0)) {
        Box(boxModifier.testTag(CHROME_TAG)) {
          content()
        }
      }
    }
  }
  val expectedAccent = if (dark) DarkLookColors.accent else LightLookColors.accent
  assertAllDestinationsDrawWholeFocusOutline(focusManager, inputModeManager, expectedAccent, surfaceLabel)
}

class NavigationChromeTest {
  @HeavyScreenshot
  @Test
  fun `bottom bar destinations draw their focus outline on all four sides in light and dark`() {
    listOf(false to "bottom-bar light", true to "bottom-bar dark").forEach { (dark, label) ->
      assertChromeDrawsWholeFocusOutlines(WidthClass.Compact, dark, Modifier.width(BarWidth), label) {
        GlorianaNavigationBar(current = Destination.Library, onSelect = {}, modifier = Modifier.fillMaxWidth())
      }
    }
  }

  @HeavyScreenshot
  @Test
  fun `labelled navigation rail destinations draw their focus outline on all four sides`() {
    assertChromeDrawsWholeFocusOutlines(WidthClass.Medium, false, Modifier.height(RailHeight), "labelled-rail") {
      LabelledNavigationRail(current = Destination.Library, onSelect = {})
    }
  }

  @HeavyScreenshot
  @Test
  fun `workbench rail destinations draw their focus outline on all four sides`() {
    assertChromeDrawsWholeFocusOutlines(WidthClass.Expanded, false, Modifier.height(RailHeight), "workbench-rail") {
      WorkbenchRail(current = Destination.Library, onSelect = {})
    }
  }
}
