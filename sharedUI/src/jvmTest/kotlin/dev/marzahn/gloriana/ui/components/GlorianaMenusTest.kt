package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.testing.containsNear
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ITEM = "Rename"
private const val PLACEHOLDER = "Pick one"
private val DividerSpace = 9.dp
private val VerticalItemMargin = 56.dp

@OptIn(ExperimentalTestApi::class)
class GlorianaMenusTest {
  @HeavyScreenshot
  @Test
  fun aMenuIsOutlinedInBorderStrongInLight() = runComposeUiTest { assertOutlined(dark = false) }

  @HeavyScreenshot
  @Test
  fun aMenuIsOutlinedInBorderStrongInDark() = runComposeUiTest { assertOutlined(dark = true) }

  @HeavyScreenshot
  @Test
  fun aDropdownFieldsMenuIsOutlinedInBorderStrongInLight() = runComposeUiTest { assertFieldOutlined(dark = false) }

  @HeavyScreenshot
  @Test
  fun aDropdownFieldsMenuIsOutlinedInBorderStrongInDark() = runComposeUiTest { assertFieldOutlined(dark = true) }

  @HeavyUi
  @Test
  fun groupedMenusPlaceOneDividerBetweenNonEmptyGroupsAndSkipEmptyOnes() = runComposeUiTest {
    showInTheme(dark = false) {
      GlorianaGroupedMenu(
        expanded = true,
        onDismiss = {},
        groups = listOf(
          MenuGroup(emptyList()),
          MenuGroup(
            listOf(
              MenuItem("First", Res.drawable.ic_add_20, {}),
              MenuItem("Second", Res.drawable.ic_add_20, {}),
            ),
          ),
          MenuGroup(emptyList()),
          MenuGroup(listOf(MenuItem("Third", Res.drawable.ic_delete, {}, danger = true))),
          MenuGroup(emptyList()),
        ),
      )
    }
    val first = onNode(hasText("First") and hasClickAction()).getBoundsInRoot()
    val second = onNode(hasText("Second") and hasClickAction()).getBoundsInRoot()
    val third = onNode(hasText("Third") and hasClickAction()).getBoundsInRoot()

    assertEquals(0.dp, second.top - first.bottom)
    assertEquals(DividerSpace, third.top - second.bottom)
  }

  @HeavyScreenshot
  @Test
  fun aDangerMenuItemDrawsInDangerTextInLight() = runComposeUiTest { assertDangerColored(dark = false) }

  @HeavyScreenshot
  @Test
  fun aDangerMenuItemDrawsInDangerTextInDark() = runComposeUiTest { assertDangerColored(dark = true) }

  @HeavyUi
  @Test
  fun aMenuAnchoredAtEitherWindowEdgeKeepsTheGutterOnCompactAndExpanded() {
    assertHorizontalEdgeGutter(windowWidth = 412, expectedGutter = 16.dp, anchorX = 0.dp)
    assertHorizontalEdgeGutter(windowWidth = 412, expectedGutter = 16.dp, anchorX = 412.dp)
    assertHorizontalEdgeGutter(windowWidth = 900, expectedGutter = 20.dp, anchorX = 0.dp)
    assertHorizontalEdgeGutter(windowWidth = 900, expectedGutter = 20.dp, anchorX = 900.dp)
  }

  @HeavyUi
  @Test
  fun aMenuAnchoredAtTopOrBottomKeepsTheVerticalMargin() {
    assertVerticalEdgeMargin(windowHeight = 600, anchorY = 0.dp)
    assertVerticalEdgeMargin(windowHeight = 600, anchorY = 600.dp)
  }

  @HeavyUi
  @Test
  fun aTallMenuCapsItsHeightBetweenVerticalMarginsAndScrolls() = runDesktopComposeUiTest(width = 412, height = 300) {
    val items = (1..12).map { MenuItem("Action $it", Res.drawable.ic_add_20, {}) }
    setContent {
      GlorianaTheme(WidthClass.of(412.dp)) {
        Box(Modifier.fillMaxSize()) {
          GlorianaMenu(expanded = true, onDismiss = {}, items = items)
        }
      }
    }
    waitForIdle()
    val first = onNode(hasText("Action 1") and hasClickAction()).getBoundsInRoot()
    assertTrue(first.top >= VerticalItemMargin, "expected top >= $VerticalItemMargin, was ${first.top}")
    onNode(hasText("Action 12") and hasClickAction()).performScrollTo()
    waitForIdle()
    val last = onNode(hasText("Action 12") and hasClickAction()).getBoundsInRoot()
    assertTrue(
      last.bottom <= 300.dp - VerticalItemMargin,
      "expected bottom <= ${300.dp - VerticalItemMargin}, was ${last.bottom}",
    )
  }

  @HeavyUi
  @Test
  fun aMenuInANarrowWindowCapsItsWidthToTheWindowLessBothGutters() =
    runDesktopComposeUiTest(width = 260, height = 500) {
      setContent {
        GlorianaTheme(WidthClass.of(260.dp)) {
          Box(Modifier.fillMaxSize()) {
            GlorianaMenu(
              expanded = true,
              onDismiss = {},
              items = listOf(
                MenuItem(
                  label = "Recall",
                  icon = Res.drawable.ic_add_20,
                  onClick = {},
                  detail = "A very long helper sentence that would exceed a narrow window width if uncapped.",
                ),
              ),
            )
          }
        }
      }
      waitForIdle()
      val bounds = onNode(hasText("Recall") and hasClickAction()).getBoundsInRoot()
      assertTrue(bounds.left >= 16.dp, "expected left >= 16.dp, was ${bounds.left}")
      assertTrue(bounds.right <= 244.dp, "expected right <= 244.dp, was ${bounds.right}")
    }

  @Test
  fun menuPositionProviderRespectsSafeAreaAndRtl() {
    val window = IntSize(412, 800)
    val bounds = menuBounds(
      windowSize = window,
      safeLeft = 10,
      safeTop = 24,
      safeRight = 12,
      safeBottom = 20,
      horizontalMarginPx = 16,
      verticalMarginPx = 48,
    )
    val provider = MenuPositionProvider(offset = IntOffset.Zero, bounds = bounds)
    val popup = IntSize(200, 300)

    val ltrStart = provider.calculatePosition(IntRect(0, 0, 0, 0), window, LayoutDirection.Ltr, popup)
    assertEquals(IntOffset(26, 72), ltrStart)
    assertEquals(TransformOrigin(0f, 0f), provider.transformOrigin)

    val ltrEnd = provider.calculatePosition(IntRect(410, 790, 410, 790), window, LayoutDirection.Ltr, popup)
    assertEquals(IntOffset(184, 432), ltrEnd)
    assertEquals(TransformOrigin(1f, 1f), provider.transformOrigin)

    val rtlStart = provider.calculatePosition(IntRect(410, 100, 410, 100), window, LayoutDirection.Rtl, popup)
    assertEquals(IntOffset(184, 100), rtlStart)

    val rtlEnd = provider.calculatePosition(IntRect(2, 100, 2, 100), window, LayoutDirection.Rtl, popup)
    assertEquals(IntOffset(26, 100), rtlEnd)
  }

  @Test
  fun menuPositionProviderUsesSingleSafeBoundsWhenPopupPassesSmallerVisibleDisplayFrame() {
    val containerSize = IntSize(412, 915)
    val bounds = menuBounds(
      windowSize = containerSize,
      safeLeft = 0,
      safeTop = 48,
      safeRight = 0,
      safeBottom = 24,
      horizontalMarginPx = 16,
      verticalMarginPx = 48,
    )
    assertEquals(IntRect(16, 96, 396, 843), bounds)

    val provider = MenuPositionProvider(offset = IntOffset(4, 6), bounds = bounds)
    val androidVisibleFrame = IntSize(412, 843)

    val bottomClamped = provider.calculatePosition(
      anchorBounds = IntRect(100, 880, 100, 880),
      windowSize = androidVisibleFrame,
      layoutDirection = LayoutDirection.Ltr,
      popupContentSize = IntSize(200, 300),
    )
    assertEquals(IntOffset(104, 543), bottomClamped)

    val tallMenu = provider.calculatePosition(
      anchorBounds = IntRect(100, 400, 100, 400),
      windowSize = androidVisibleFrame,
      layoutDirection = LayoutDirection.Ltr,
      popupContentSize = IntSize(200, bounds.height),
    )
    assertEquals(IntOffset(104, 96), tallMenu)
  }

  @Test
  fun menuPositionProviderComputesTransformOriginForOverlapAndZeroSizeMenus() {
    val window = IntSize(412, 800)
    val bounds = menuBounds(
      windowSize = window,
      safeLeft = 0,
      safeTop = 0,
      safeRight = 0,
      safeBottom = 0,
      horizontalMarginPx = 16,
      verticalMarginPx = 48,
    )
    val provider = MenuPositionProvider(offset = IntOffset.Zero, bounds = bounds)

    provider.calculatePosition(
      anchorBounds = IntRect(100, 200, 200, 240),
      windowSize = window,
      layoutDirection = LayoutDirection.Ltr,
      popupContentSize = IntSize(200, 100),
    )
    assertEquals(TransformOrigin(0.25f, 0f), provider.transformOrigin)

    provider.calculatePosition(
      anchorBounds = IntRect(300, 200, 360, 240),
      windowSize = window,
      layoutDirection = LayoutDirection.Ltr,
      popupContentSize = IntSize(200, 100),
    )
    assertEquals(TransformOrigin(0.85f, 0f), provider.transformOrigin)

    provider.calculatePosition(
      anchorBounds = IntRect(100, 100, 200, 700),
      windowSize = window,
      layoutDirection = LayoutDirection.Ltr,
      popupContentSize = IntSize(200, 300),
    )
    assertEquals(TransformOrigin(0.25f, 124f / 300f), provider.transformOrigin)

    provider.calculatePosition(
      anchorBounds = IntRect(0, 100, 200, 120),
      windowSize = window,
      layoutDirection = LayoutDirection.Ltr,
      popupContentSize = IntSize(0, 100),
    )
    assertEquals(TransformOrigin(0f, 0f), provider.transformOrigin)

    provider.calculatePosition(
      anchorBounds = IntRect(100, 20, 200, 780),
      windowSize = window,
      layoutDirection = LayoutDirection.Ltr,
      popupContentSize = IntSize(100, 0),
    )
    assertEquals(TransformOrigin(0.5f, 0f), provider.transformOrigin)
  }

  @HeavyUi
  @Test
  fun closingAMenuAnimatesOutThroughDropdownMenuPopupBeforeLeavingComposition() = runComposeUiTest {
    var expanded by mutableStateOf(true)
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        GlorianaMenu(expanded = expanded, onDismiss = {}, items = listOf(MenuItem(ITEM, Res.drawable.ic_add_20, {})))
      }
    }
    waitForIdle()
    onNode(hasText(ITEM) and hasClickAction()).assertExists()

    mainClock.autoAdvance = false
    expanded = false
    mainClock.advanceTimeByFrame()
    onNode(hasText(ITEM) and hasClickAction()).assertExists()

    mainClock.autoAdvance = true
    waitForIdle()
    onNode(hasText(ITEM) and hasClickAction()).assertDoesNotExist()
  }

  @HeavyUi
  @Test
  fun aTallMenuRespectsSimulatedSafeAreaInsetsAndScrollsInsideThem() =
    runDesktopComposeUiTest(width = 412, height = 400) {
      val safeLeft = 10.dp
      val safeTop = 48.dp
      val safeRight = 12.dp
      val safeBottom = 24.dp
      val gutter = 16.dp
      setContent {
        GlorianaTheme(WidthClass.of(412.dp)) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.offset(x = 0.dp, y = 0.dp).size(0.dp)) {
              GlorianaMenu(
                expanded = true,
                onDismiss = {},
                safeArea = WindowInsets(left = safeLeft, top = safeTop, right = safeRight, bottom = safeBottom),
              ) {
                for (index in 1..12) {
                  DropdownMenuItem(text = { Text("Action $index") }, onClick = {})
                }
              }
            }
          }
        }
      }
      waitForIdle()
      val first = onNode(hasText("Action 1") and hasClickAction()).getBoundsInRoot()
      val minLeft = safeLeft + gutter
      val maxRight = 412.dp - safeRight - gutter
      val minTop = safeTop + VerticalItemMargin
      val maxBottom = 400.dp - safeBottom - VerticalItemMargin
      assertTrue(first.left >= minLeft, "expected left >= $minLeft, was ${first.left}")
      assertTrue(first.right <= maxRight, "expected right <= $maxRight, was ${first.right}")
      assertTrue(first.top >= minTop, "expected top >= $minTop, was ${first.top}")
      onNode(hasText("Action 12") and hasClickAction()).performScrollTo()
      waitForIdle()
      val last = onNode(hasText("Action 12") and hasClickAction()).getBoundsInRoot()
      assertTrue(last.bottom <= maxBottom, "expected bottom <= $maxBottom, was ${last.bottom}")
    }

  private fun assertHorizontalEdgeGutter(windowWidth: Int, expectedGutter: Dp, anchorX: Dp) =
    runDesktopComposeUiTest(width = windowWidth, height = 600) {
      setContent {
        GlorianaTheme(WidthClass.of(windowWidth.dp)) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.offset(x = anchorX, y = 120.dp).size(0.dp)) {
              GlorianaMenu(
                expanded = true,
                onDismiss = {},
                items = listOf(MenuItem(ITEM, Res.drawable.ic_add_20, {})),
              )
            }
          }
        }
      }
      waitForIdle()
      val bounds = onNode(hasText(ITEM) and hasClickAction()).getBoundsInRoot()
      assertTrue(bounds.left >= expectedGutter, "expected left >= $expectedGutter, was ${bounds.left}")
      assertTrue(
        bounds.right <= windowWidth.dp - expectedGutter,
        "expected right <= ${windowWidth.dp - expectedGutter}, was ${bounds.right}",
      )
    }

  private fun assertVerticalEdgeMargin(windowHeight: Int, anchorY: Dp) =
    runDesktopComposeUiTest(width = 412, height = windowHeight) {
      setContent {
        GlorianaTheme(WidthClass.of(412.dp)) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.offset(x = 120.dp, y = anchorY).size(0.dp)) {
              GlorianaMenu(
                expanded = true,
                onDismiss = {},
                items = listOf(MenuItem(ITEM, Res.drawable.ic_add_20, {})),
              )
            }
          }
        }
      }
      waitForIdle()
      val bounds = onNode(hasText(ITEM) and hasClickAction()).getBoundsInRoot()
      assertTrue(bounds.top >= VerticalItemMargin, "expected top >= $VerticalItemMargin, was ${bounds.top}")
      assertTrue(
        bounds.bottom <= windowHeight.dp - VerticalItemMargin,
        "expected bottom <= ${windowHeight.dp - VerticalItemMargin}, was ${bounds.bottom}",
      )
    }

  private fun ComposeUiTest.assertDangerColored(dark: Boolean) {
    var danger = Color.Unspecified
    setContent {
      GlorianaTheme(WidthClass.of(400.dp), dark = dark) {
        danger = GlorianaTheme.colors.dangerText
        GlorianaMenu(
          expanded = true,
          onDismiss = {},
          items = listOf(MenuItem("Delete", Res.drawable.ic_delete, {}, danger = true)),
        )
      }
    }
    waitForIdle()
    val pixels = onNode(hasText("Delete") and hasClickAction()).captureToImage().toPixelMap()
    assertTrue(pixels.containsNear(danger), "expected dangerText $danger pixels in Delete menu row")
  }

  private fun ComposeUiTest.assertOutlined(dark: Boolean) {
    val outline = showInTheme(dark) {
      GlorianaMenu(expanded = true, onDismiss = {}, items = listOf(MenuItem(ITEM, Res.drawable.ic_add_20, {})))
    }
    assertSidesAre(outline)
  }

  private fun ComposeUiTest.assertFieldOutlined(dark: Boolean) {
    val outline = showInTheme(dark) {
      GlorianaDropdownField(null, listOf(ITEM), { it }, {}, placeholder = PLACEHOLDER)
    }
    onNode(hasText(PLACEHOLDER)).performClick()
    waitForIdle()
    assertSidesAre(outline)
  }

  private fun ComposeUiTest.showInTheme(dark: Boolean, content: @Composable () -> Unit): () -> Color {
    var outline = Color.Unspecified
    setContent {
      GlorianaTheme(WidthClass.of(400.dp), dark = dark) {
        outline = GlorianaTheme.colors.borderStrong
        content()
      }
    }
    waitForIdle()
    return { outline }
  }

  private fun ComposeUiTest.assertSidesAre(expected: () -> Color) {
    val outline = expected()
    val pixels = onNode(hasText(ITEM) and hasClickAction()).captureToImage().toPixelMap()
    val middle = pixels.height / 2
    val edges = listOf(pixels[0, middle], pixels[pixels.width - 1, middle])
    assertTrue(edges.all { it.near(outline) }, "the menu's sides are $edges, expected the outline $outline")
  }

  @HeavyUi
  @Test
  fun selectMarksChosenOptionWithSemanticsCheckAndTintAndStaysTouchHeightOnExpanded() = runComposeUiTest {
    var accentSoft = Color.Unspecified
    var selected by mutableStateOf<String?>("Alpha")
    setContent {
      GlorianaTheme(WidthClass.Expanded) {
        accentSoft = GlorianaTheme.colors.accentSoft
        GlorianaDropdownField(
          selected = selected,
          options = listOf("Alpha", "Beta"),
          label = { it },
          onSelect = { selected = it },
          placeholder = PLACEHOLDER,
          modifier = Modifier.testTag("select-field"),
        )
      }
    }
    onNodeWithTag("select-field").assertHeightIsEqualTo(ElizabethTokens.targetTouch)
    onNode(hasText("Alpha")).performClick()
    waitForIdle()
    val chosen = onAllNodes(hasText("Alpha") and hasClickAction())[1]
    val other = onNode(hasText("Beta") and hasClickAction())
    chosen.assertIsSelected()
    other.assertIsNotSelected()
    onNodeWithTag(SELECT_CHECK_TAG, useUnmergedTree = true).assertExists()
    val chosenPixels = chosen.captureToImage().toPixelMap()
    assertTrue(chosenPixels.containsNear(accentSoft), "chosen option should keep accentSoft fill")
  }

  @HeavyUi
  @Test
  fun selectDoesNotOpenWhenLoadingOrEmpty() = runComposeUiTest {
    var loading by mutableStateOf(true)
    var options by mutableStateOf(listOf("Alpha"))
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        GlorianaDropdownField(
          selected = null,
          options = options,
          label = { it },
          onSelect = {},
          placeholder = PLACEHOLDER,
          loading = loading,
        )
      }
    }
    onNode(hasText(PLACEHOLDER)).performClick()
    waitForIdle()
    onNodeWithTag(SELECT_MENU_TAG).assertDoesNotExist()

    loading = false
    options = emptyList()
    waitForIdle()
    onNode(hasText(PLACEHOLDER)).performClick()
    waitForIdle()
    onNodeWithTag(SELECT_MENU_TAG).assertDoesNotExist()

    options = listOf("Alpha")
    waitForIdle()
    onNode(hasText(PLACEHOLDER)).performClick()
    waitForIdle()
    onNodeWithTag(SELECT_MENU_TAG).assertExists()
  }
}
