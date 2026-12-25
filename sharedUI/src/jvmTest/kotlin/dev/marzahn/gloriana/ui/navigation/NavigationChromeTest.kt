package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DividerDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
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
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.assertPixelNear
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.FocusRingCenterOffset
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertTrue

private const val CHROME_TAG = "navigation-chrome"
private val BarWidth = 360.dp
private val RailHeight = 480.dp
private val StartCutoutInset = 26.dp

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
private fun runChromeHarness(
  widthClass: WidthClass,
  boxModifier: Modifier,
  dark: Boolean = false,
  content: @Composable () -> Unit,
  verify: ComposeUiTest.(FocusManager, InputModeManager) -> Unit,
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
  verify(focusManager, inputModeManager)
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.selectedIndicatorColumns(surfaceLabel: String): List<Int> {
  val selectedBounds = onAllNodes(TabMatcher)[Destination.entries.indexOf(Destination.Library)]
    .fetchSemanticsNode()
    .boundsInRoot
  val pixels = onNodeWithTag(CHROME_TAG).captureToImage().toPixelMap()
  val topRow = selectedBounds.top.roundToInt().coerceIn(0, pixels.height - 1)
  val bottomRow = selectedBounds.bottom.roundToInt().coerceIn(topRow, pixels.height - 1)
  val columns = (0 until pixels.width).filter { x ->
    (topRow..bottomRow).any { y -> pixels[x, y].near(LightLookColors.accentSoft) }
  }
  assertTrue(columns.isNotEmpty(), "$surfaceLabel selected indicator not found")
  return columns
}

@OptIn(ExperimentalTestApi::class)
private fun assertChromeDrawsWholeFocusOutlines(
  widthClass: WidthClass,
  dark: Boolean,
  boxModifier: Modifier,
  surfaceLabel: String,
  content: @Composable () -> Unit,
) = runChromeHarness(widthClass, boxModifier, dark, content = content) { focusManager, inputModeManager ->
  val expectedAccent = if (dark) DarkLookColors.accent else LightLookColors.accent
  assertAllDestinationsDrawWholeFocusOutline(focusManager, inputModeManager, expectedAccent, surfaceLabel)
}

@OptIn(ExperimentalTestApi::class)
private fun assertRailKeepsContentWidthBesideStartInset(
  widthClass: WidthClass,
  surfaceLabel: String,
  content: @Composable () -> Unit,
) {
  var unclippedIndicatorWidth = 0.dp
  var unclippedIndicatorCenter = 0.dp
  var chromeWidthWithoutInset = 0.dp
  runChromeHarness(widthClass, Modifier.height(RailHeight), content = content) { _, _ ->
    waitForIdle()
    val columns = selectedIndicatorColumns("$surfaceLabel baseline")
    unclippedIndicatorWidth = with(density) { (columns.last() - columns.first() + 1).toDp() }
    unclippedIndicatorCenter = with(density) { ((columns.first() + columns.last() + 1) / 2f).toDp() }
    chromeWidthWithoutInset = onNodeWithTag(CHROME_TAG).getUnclippedBoundsInRoot().width
  }
  runChromeHarness(
    widthClass = widthClass,
    boxModifier = Modifier.height(RailHeight),
    content = {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(left = StartCutoutInset), content)
    },
  ) { focusManager, inputModeManager ->
    waitForIdle()
    val chromeBounds = onNodeWithTag(CHROME_TAG).fetchSemanticsNode().boundsInRoot
    val startInsetPx = with(density) { StartCutoutInset.toPx() }
    val dividerWidthPx = with(density) { DividerDefaults.Thickness.toPx() }
    val widthBesideInset = with(density) { (chromeBounds.width - startInsetPx).toDp() }
    assertOn(chromeWidthWithoutInset, widthBesideInset, "$surfaceLabel width beside inset")

    val indicatorColumns = selectedIndicatorColumns(surfaceLabel)
    val contentStart = startInsetPx.roundToInt()
    val dividerLeft = (chromeBounds.width - dividerWidthPx).roundToInt()
    assertTrue(
      indicatorColumns.first() > contentStart && indicatorColumns.last() < dividerLeft,
      "$surfaceLabel selected indicator [${indicatorColumns.first()}..${indicatorColumns.last()}] " +
        "outside rail content [$contentStart..$dividerLeft)",
    )
    val indicatorWidth = with(density) { (indicatorColumns.last() - indicatorColumns.first() + 1).toDp() }
    assertOn(unclippedIndicatorWidth, indicatorWidth, "$surfaceLabel selected indicator width")
    val indicatorCenter = with(density) { ((indicatorColumns.first() + indicatorColumns.last() + 1) / 2f).toDp() }
    assertOn(StartCutoutInset + unclippedIndicatorCenter, indicatorCenter, "$surfaceLabel selected indicator centre")

    assertAllDestinationsDrawWholeFocusOutline(focusManager, inputModeManager, LightLookColors.accent, surfaceLabel)
  }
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

  @HeavyScreenshot
  @Test
  fun `labelled navigation rail keeps its content width and whole indicator beside a start inset`() {
    assertRailKeepsContentWidthBesideStartInset(WidthClass.Medium, "labelled-rail inset") {
      LabelledNavigationRail(current = Destination.Library, onSelect = {})
    }
  }

  @HeavyScreenshot
  @Test
  fun `workbench rail keeps its content width and whole indicator beside a start inset`() {
    assertRailKeepsContentWidthBesideStartInset(WidthClass.Expanded, "workbench-rail inset") {
      WorkbenchRail(current = Destination.Library, onSelect = {})
    }
  }
}
