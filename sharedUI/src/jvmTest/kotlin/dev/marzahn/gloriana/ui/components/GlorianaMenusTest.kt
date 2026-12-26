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
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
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
import dev.marzahn.gloriana.ui.testing.assertInside
import dev.marzahn.gloriana.ui.testing.containsNear
import dev.marzahn.gloriana.ui.testing.near
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ITEM = "Rename"
private const val PLACEHOLDER = "Pick one"
private const val MENU_TAG = "menu"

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
          MenuGroup(listOf(MenuItem("Third", Res.drawable.ic_add_20, {}))),
          MenuGroup(listOf(MenuItem("Fourth", Res.drawable.ic_delete, {}, tone = MenuItemTone.Danger))),
          MenuGroup(emptyList()),
        ),
      )
    }
    val (first, second, third, fourth) = listOf("First", "Second", "Third", "Fourth").map { label ->
      onNode(hasText(label) and hasClickAction()).getBoundsInRoot()
    }

    assertEquals(first.bottom, second.top, "items of one group follow each other")
    assertTrue(fourth.top > third.bottom, "a divider needs room between $third and $fourth")
    assertEquals(fourth.top - third.bottom, third.top - second.bottom, "an empty group adds no second divider")
  }

  @HeavyScreenshot
  @Test
  fun aDangerMenuItemDrawsInDangerTextInLight() = runComposeUiTest { assertDangerColored(dark = false) }

  @HeavyScreenshot
  @Test
  fun aDangerMenuItemDrawsInDangerTextInDark() = runComposeUiTest { assertDangerColored(dark = true) }

  @HeavyUi
  @Test
  fun aMenuAnchoredAtAnyWindowEdgeStaysClearOfItOnCompactAndExpanded() {
    assertKeepsClearOfTheWindowEdges(DpSize(412.dp, 600.dp), DpOffset(0.dp, 120.dp))
    assertKeepsClearOfTheWindowEdges(DpSize(412.dp, 600.dp), DpOffset(412.dp, 120.dp))
    assertKeepsClearOfTheWindowEdges(DpSize(900.dp, 600.dp), DpOffset(0.dp, 120.dp))
    assertKeepsClearOfTheWindowEdges(DpSize(900.dp, 600.dp), DpOffset(900.dp, 120.dp))
    assertKeepsClearOfTheWindowEdges(DpSize(412.dp, 600.dp), DpOffset(120.dp, 0.dp))
    assertKeepsClearOfTheWindowEdges(DpSize(412.dp, 600.dp), DpOffset(120.dp, 600.dp))
  }

  @HeavyUi
  @Test
  fun aTallMenuStaysInsideTheWindowAndScrolls() = runDesktopComposeUiTest(width = 412, height = 300) {
    val items = (1..12).map { MenuItem("Action $it", Res.drawable.ic_add_20, {}) }
    setContent {
      GlorianaTheme(WidthClass.of(412.dp)) {
        Box(Modifier.fillMaxSize()) {
          GlorianaMenu(expanded = true, onDismiss = {}, items = items, modifier = Modifier.testTag(MENU_TAG))
        }
      }
    }
    waitForIdle()
    val menu = onNodeWithTag(MENU_TAG).getBoundsInRoot()
    assertTrue(menu.top > 0.dp && menu.bottom < 300.dp, "the menu $menu touches the window's top or foot")
    assertScrollsIntoView(menu, "Action 12")
  }

  private fun ComposeUiTest.assertScrollsIntoView(menu: DpRect, label: String) {
    val item = onNode(hasText(label) and hasClickAction())
    item.performScrollTo()
    waitForIdle()
    assertInside(menu, item.getUnclippedBoundsInRoot(), label)
  }

  @HeavyUi
  @Test
  fun aMenuInANarrowWindowStaysClearOfBothSides() =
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
      assertTrue(bounds.left > 0.dp && bounds.right < 260.dp, "the menu $bounds touches a side of the window")
    }

  @Test
  fun menuPositionProviderRespectsSafeAreaAndRtl() {
    val window = IntSize(412, 800)
    val bounds = menuBounds(
      safeWindow = IntRect(left = 10, top = 24, right = window.width - 12, bottom = window.height - 20),
      margin = IntSize(16, 48),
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
      safeWindow = IntRect(left = 0, top = 48, right = containerSize.width, bottom = containerSize.height - 24),
      margin = IntSize(16, 48),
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
    val bounds = menuBounds(safeWindow = IntRect(IntOffset.Zero, window), margin = IntSize(16, 48))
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
    runDesktopComposeUiTest(width = 412, height = 600) {
      val inset = 100.dp
      val safeArea = DpRect(left = inset, top = inset, right = 412.dp - inset, bottom = 600.dp - inset)
      setContent {
        GlorianaTheme(WidthClass.of(412.dp)) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.offset(x = 0.dp, y = 0.dp).size(0.dp)) {
              GlorianaMenu(
                expanded = true,
                onDismiss = {},
                modifier = Modifier.testTag(MENU_TAG),
                safeArea = WindowInsets(left = inset, top = inset, right = inset, bottom = inset),
              ) {
                for (index in 1..12) {
                  DropdownMenuItem(text = { Text("Action $index is long enough to fill the menu") }, onClick = {})
                }
              }
            }
          }
        }
      }
      waitForIdle()
      val menu = onNodeWithTag(MENU_TAG).getBoundsInRoot()
      assertInside(safeArea, menu, "the menu")
      assertScrollsIntoView(menu, "Action 12 is long enough to fill the menu")
    }

  private fun assertKeepsClearOfTheWindowEdges(window: DpSize, anchor: DpOffset) =
    runDesktopComposeUiTest(width = window.width.value.toInt(), height = window.height.value.toInt()) {
      setContent {
        GlorianaTheme(WidthClass.of(window.width)) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.offset(x = anchor.x, y = anchor.y).size(0.dp)) {
              GlorianaMenu(
                expanded = true,
                onDismiss = {},
                items = listOf(MenuItem(ITEM, Res.drawable.ic_add_20, {})),
                modifier = Modifier.testTag(MENU_TAG),
              )
            }
          }
        }
      }
      waitForIdle()
      val bounds = onNodeWithTag(MENU_TAG).getBoundsInRoot()
      assertTrue(bounds.left > 0.dp && bounds.right < window.width, "$bounds touches a side of $window from $anchor")
      assertTrue(bounds.top > 0.dp && bounds.bottom < window.height, "$bounds touches top or foot of $window")
    }

  private fun ComposeUiTest.assertDangerColored(dark: Boolean) {
    var danger = Color.Unspecified
    setContent {
      GlorianaTheme(WidthClass.of(400.dp), dark = dark) {
        danger = GlorianaTheme.colors.dangerText
        GlorianaMenu(
          expanded = true,
          onDismiss = {},
          items = listOf(MenuItem("Delete", Res.drawable.ic_delete, {}, tone = MenuItemTone.Danger)),
        )
      }
    }
    waitForIdle()
    val pixels = onNode(hasText("Delete") and hasClickAction()).captureToImage().toPixelMap()
    assertTrue(pixels.containsNear(danger), "expected dangerText $danger pixels in Delete menu row")
  }

  private fun ComposeUiTest.assertOutlined(dark: Boolean) {
    val outline = outlineOfShown(dark) {
      GlorianaMenu(expanded = true, onDismiss = {}, items = listOf(MenuItem(ITEM, Res.drawable.ic_add_20, {})))
    }
    assertSidesAre(outline)
  }

  private fun ComposeUiTest.assertFieldOutlined(dark: Boolean) {
    val outline = outlineOfShown(dark) {
      GlorianaDropdownField(null, listOf(ITEM), { it }, {}, placeholder = PLACEHOLDER)
    }
    onNode(hasText(PLACEHOLDER)).performClick()
    waitForIdle()
    assertSidesAre(outline)
  }

  private fun ComposeUiTest.showInTheme(dark: Boolean, content: @Composable () -> Unit) {
    setContent {
      GlorianaTheme(WidthClass.of(400.dp), dark = dark) { content() }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.outlineOfShown(dark: Boolean, content: @Composable () -> Unit): () -> Color {
    var outline = Color.Unspecified
    showInTheme(dark) {
      outline = GlorianaTheme.colors.borderStrong
      content()
    }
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
