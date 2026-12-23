package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.navigation.LocalScreenInsets
import dev.marzahn.gloriana.ui.testing.HideCountingKeyboard
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal const val SCRIM = "Close navigation menu"
private const val PANE_TITLE = "Navigation menu"
private const val CONTENT = "Panel content"
private const val SIDEWAYS = "sideways"
private const val SLOW_MILLIS = 4_000L
private const val FLING_MILLIS = 40L
private const val FLING_SHARE = 0.4f
private const val DRAG_STEPS = 20
private const val FRAME_MILLIS = 16L
private const val SLIDE_FRAMES = 12
private const val SLIDE_SETTLED_MILLIS = 2_000L
private val Phone = 400.dp
private val Tall = 800.dp
private val PaneWithFractionalSheet = 391.dp

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SidePanelTest {
  private class Panel(open: Boolean = true, available: Boolean = true) {
    var open by mutableStateOf(open)
    var available by mutableStateOf(available)
    val changes = mutableListOf<Boolean>()

    fun modal() = ModalPanel(open = open && available, swipeable = available) { opens ->
      changes += opens
      open = opens
    }
  }

  private fun ComposeUiTest.showModal(
    panel: Panel,
    direction: LayoutDirection = LayoutDirection.Ltr,
    keyboard: HideCountingKeyboard = HideCountingKeyboard(),
    insets: WindowInsets = WindowInsets(0),
  ) {
    setContent {
      CompositionLocalProvider(
        LocalLayoutDirection provides direction,
        LocalSoftwareKeyboardController provides keyboard,
        LocalScreenInsets provides insets,
      ) {
        Box(Modifier.size(Phone, Tall)) {
          GlorianaTheme(WidthClass.of(Phone)) {
            ModalSidePanel(panel.modal(), panel = { Text(CONTENT) }, Modifier.fillMaxSize()) {
              Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(80.dp).horizontalScroll(rememberScrollState()).testTag(SIDEWAYS)) {
                  Box(Modifier.width(Phone * 3).height(80.dp))
                }
              }
            }
          }
        }
      }
    }
    waitForIdle()
  }

  private fun sheet() = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, PANE_TITLE)

  private fun ComposeUiTest.panelShown(): Boolean = onAllNodes(hasText(CONTENT)).fetchSemanticsNodes().isNotEmpty()

  private fun ComposeUiTest.contentLeft(): Dp = onNodeWithText(CONTENT).getUnclippedBoundsInRoot().left

  private fun ComposeUiTest.drag(onTag: String? = null, towardRight: Float, durationMillis: Long, fromShare: Float) {
    val node = if (onTag != null) onNodeWithTag(onTag) else onRoot()
    node.performTouchInput { dragAcross(fromShare, towardRight, durationMillis) }
    waitForIdle()
  }

  private fun TouchInjectionScope.dragAcross(fromShare: Float, towardRight: Float, durationMillis: Long) {
    val step = Offset(width * towardRight / DRAG_STEPS, 0f)
    down(Offset(width * fromShare, height * 0.5f))
    repeat(DRAG_STEPS) {
      advanceEventTime(durationMillis / DRAG_STEPS)
      moveBy(step)
    }
    up()
  }

  @Test
  fun `the open sheet's surface reaches the top edge while its content starts under the top inset once`() =
    runComposeUiTest {
      val topInset = 40.dp
      showModal(Panel(), insets = WindowInsets(top = topInset, bottom = 24.dp))

      val sheet = onNode(sheet()).getUnclippedBoundsInRoot()
      val window = onRoot().getUnclippedBoundsInRoot()
      assertEquals(window.top, sheet.top, "sheet surface reaches the window's top edge")

      val content = onNodeWithText(CONTENT).getUnclippedBoundsInRoot()
      assertEquals(topInset, content.top, "content starts right at the top inset without double top padding")

      val pixels = onRoot().captureToImage().toPixelMap()
      val probeX = with(density) { (Phone - 24.dp).roundToPx() }
      val topEdgeY = with(density) { 10.dp.roundToPx() }
      val belowInsetY = with(density) { 60.dp.roundToPx() }
      assertEquals(LightLookColors.raised, pixels[probeX, topEdgeY], "sheet surface fills behind the status bar")
      assertEquals(LightLookColors.raised, pixels[probeX, belowInsetY], "sheet surface continues below the top inset")
    }

  @Test
  fun `the open sheet sits at the end edge, leaves scrim to tap, its content laid out in the app's direction`() =
    runComposeUiTest {
      showModal(Panel())

      val sheet = onNode(sheet()).getUnclippedBoundsInRoot()
      assertEquals(Phone, sheet.right)
      assertTrue(sheet.left > 0.dp, "the sheet $sheet covers the whole screen")
      assertEquals(sheet.left, contentLeft())
    }

  @Test
  fun `in a right-to-left layout the open sheet sits at the left edge`() = runComposeUiTest {
    showModal(Panel(), LayoutDirection.Rtl)

    val sheet = onNode(sheet()).getUnclippedBoundsInRoot()
    assertEquals(onRoot().getUnclippedBoundsInRoot().left, sheet.left)
    assertEquals(sheet.right, onNodeWithText(CONTENT).getUnclippedBoundsInRoot().right)
  }

  @Test
  fun `the sheet's dismiss action closes it`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)

    onNode(sheet()).performSemanticsAction(SemanticsActions.Dismiss)
    waitForIdle()

    assertEquals(listOf(false), panel.changes)
    assertFalse(panelShown(), "the closed panel's content is gone")
  }

  @Test
  fun `a tap on the scrim closes the sheet`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)

    onNodeWithContentDescription(SCRIM).assertHasClickAction().performTouchInput { click(Offset(8f, height / 2f)) }
    waitForIdle()

    assertEquals(listOf(false), panel.changes)
  }

  @Test
  fun `the toggle opens and closes the sheet without reporting a change back`() = runComposeUiTest {
    val panel = Panel(open = false)
    showModal(panel)
    assertFalse(panelShown(), "the closed panel's content is not composed")

    panel.open = true
    waitForIdle()
    assertTrue(panelShown())

    panel.open = false
    waitForIdle()
    assertFalse(panelShown())
    assertEquals(emptyList(), panel.changes)
  }

  private fun ComposeUiTest.reverseOnEachFrameOfTheSlide(panel: Panel, afterReversal: (frame: Int) -> Unit) {
    val resting = panel.open
    mainClock.autoAdvance = false
    for (frame in 1..SLIDE_FRAMES) {
      panel.open = !resting
      mainClock.advanceTimeBy(FRAME_MILLIS * frame)
      panel.open = resting
      mainClock.advanceTimeBy(SLIDE_SETTLED_MILLIS)
      afterReversal(frame)
    }
    assertEquals(emptyList(), panel.changes)
  }

  @Test
  fun `a sheet opened again while it slides shut rests fully open`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)

    reverseOnEachFrameOfTheSlide(panel) { frame ->
      assertEquals(Phone, onNode(sheet()).getUnclippedBoundsInRoot().right, "opened again on frame $frame")
    }
  }

  @Test
  fun `a sheet closed again while it slides open rests fully closed`() = runComposeUiTest {
    val panel = Panel(open = false)
    showModal(panel)

    reverseOnEachFrameOfTheSlide(panel) { frame ->
      assertFalse(panelShown(), "closed again on frame $frame")
      onNodeWithContentDescription(SCRIM).assertDoesNotExist()
    }
  }

  private fun ComposeUiTest.showMovable(panel: Panel, inSecondPlace: () -> Boolean) {
    setContent {
      val movable = remember {
        movableContentOf {
          ModalSidePanel(panel.modal(), panel = { Text(CONTENT) }, Modifier.fillMaxSize()) {}
        }
      }
      GlorianaTheme(WidthClass.of(Phone)) {
        val window = Modifier.size(Phone, Tall)
        if (inSecondPlace()) Row(window) { movable() } else Box(window) { movable() }
      }
    }
    waitForIdle()
  }

  @Test
  fun `a sheet let go of just before the app's layout moves it still settles fully open`() = runComposeUiTest {
    val panel = Panel()
    var moved by mutableStateOf(false)
    showMovable(panel) { moved }
    mainClock.autoAdvance = false

    onRoot().performTouchInput { dragAcross(fromShare = 0.3f, towardRight = 0.25f, durationMillis = SLOW_MILLIS) }
    mainClock.advanceTimeBy(FRAME_MILLIS * 3)
    val letGo = onNode(sheet()).getUnclippedBoundsInRoot().right
    assertTrue(letGo > Phone, "the sheet is still sliding back ($letGo)")
    moved = true
    mainClock.advanceTimeBy(SLIDE_SETTLED_MILLIS)

    assertEquals(Phone, onNode(sheet()).getUnclippedBoundsInRoot().right)
  }

  @Test
  fun `a sheet held still between its edges stays under the finger`() = runComposeUiTest {
    showModal(Panel())
    mainClock.autoAdvance = false

    onRoot().performTouchInput {
      down(Offset(width * 0.3f, height * 0.5f))
      repeat(DRAG_STEPS) { moveBy(Offset(width * 0.25f / DRAG_STEPS, 0f)) }
    }
    mainClock.advanceTimeBy(FRAME_MILLIS * 2)
    val held = onNode(sheet()).getUnclippedBoundsInRoot().right
    assertTrue(held > Phone, "the finger pulled the sheet toward its edge ($held)")
    mainClock.advanceTimeBy(SLIDE_SETTLED_MILLIS)

    assertEquals(held, onNode(sheet()).getUnclippedBoundsInRoot().right)
  }

  @Test
  fun `a slow drag past half the sheet's width toward its edge closes it`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)

    drag(towardRight = 0.6f, durationMillis = SLOW_MILLIS, fromShare = 0.3f)

    assertEquals(listOf(false), panel.changes)
  }

  @Test
  fun `a slow drag short of half the sheet's width settles back open`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)
    val resting = contentLeft()

    drag(towardRight = 0.25f, durationMillis = SLOW_MILLIS, fromShare = 0.3f)

    assertEquals(emptyList(), panel.changes)
    assertEquals(resting, contentLeft())
  }

  @Test
  fun `a fast fling short of half the sheet's width toward its edge closes it`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)

    drag(towardRight = FLING_SHARE, durationMillis = FLING_MILLIS, fromShare = 0.3f)

    assertEquals(listOf(false), panel.changes)
  }

  @Test
  fun `the same distance dragged slowly settles back open`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)

    drag(towardRight = FLING_SHARE, durationMillis = SLOW_MILLIS, fromShare = 0.3f)

    assertEquals(emptyList(), panel.changes)
  }

  @Test
  fun `a slow swipe over the content toward the start edge opens the sheet`() = runComposeUiTest {
    val panel = Panel(open = false)
    showModal(panel)

    drag(towardRight = -0.6f, durationMillis = SLOW_MILLIS, fromShare = 0.9f)

    assertEquals(listOf(true), panel.changes)
    assertTrue(panelShown())
  }

  @Test
  fun `a fast fling over the content toward the start edge opens the sheet`() = runComposeUiTest {
    val panel = Panel(open = false)
    showModal(panel)

    drag(towardRight = -FLING_SHARE, durationMillis = FLING_MILLIS, fromShare = 0.8f)

    assertEquals(listOf(true), panel.changes)
  }

  @Test
  fun `the sheet follows the finger while a swipe opens it`() = runComposeUiTest {
    showModal(Panel(open = false))

    onRoot().performTouchInput {
      down(Offset(width * 0.9f, height * 0.5f))
      moveBy(Offset(-width * 0.3f, 0f))
    }
    waitForIdle()

    assertTrue(panelShown(), "the panel shows while it is dragged in")
    assertTrue(contentLeft() < Phone, "the dragged sheet ${contentLeft()} is on screen")
  }

  @Test
  fun `a swipe toward the end edge over the closed sheet's content doesn't open it`() = runComposeUiTest {
    val panel = Panel(open = false)
    showModal(panel)

    drag(towardRight = 0.6f, durationMillis = SLOW_MILLIS, fromShare = 0.2f)

    assertEquals(emptyList(), panel.changes)
  }

  @Test
  fun `a swipe over content that scrolls sideways scrolls it and doesn't open the sheet`() = runComposeUiTest {
    val panel = Panel(open = false)
    showModal(panel)

    drag(onTag = SIDEWAYS, towardRight = -0.6f, durationMillis = SLOW_MILLIS, fromShare = 0.9f)

    assertEquals(emptyList(), panel.changes)
  }

  @Test
  fun `opening the sheet by its toggle hides the keyboard, and closing it doesn't hide it again`() =
    runComposeUiTest {
      val panel = Panel(open = false)
      val keyboard = HideCountingKeyboard()
      showModal(panel, keyboard = keyboard)
      assertEquals(0, keyboard.hides, "a closed sheet leaves the keyboard alone")

      panel.open = true
      waitForIdle()
      assertEquals(1, keyboard.hides)

      panel.open = false
      waitForIdle()
      assertEquals(1, keyboard.hides)
    }

  @Test
  fun `opening the sheet by a swipe hides the keyboard`() = runComposeUiTest {
    val panel = Panel(open = false)
    val keyboard = HideCountingKeyboard()
    showModal(panel, keyboard = keyboard)

    drag(towardRight = -0.6f, durationMillis = SLOW_MILLIS, fromShare = 0.9f)

    assertEquals(listOf(true), panel.changes)
    assertEquals(1, keyboard.hides)
  }

  @Test
  fun `a swipe that settles back closed leaves the keyboard alone`() = runComposeUiTest {
    val panel = Panel(open = false)
    val keyboard = HideCountingKeyboard()
    showModal(panel, keyboard = keyboard)

    drag(towardRight = -0.2f, durationMillis = SLOW_MILLIS, fromShare = 0.9f)

    assertEquals(emptyList(), panel.changes)
    assertEquals(0, keyboard.hides)
  }

  @Test
  fun `while the panel isn't available a swipe doesn't open it`() = runComposeUiTest {
    val panel = Panel(open = false, available = false)
    showModal(panel)

    drag(towardRight = -0.6f, durationMillis = SLOW_MILLIS, fromShare = 0.9f)

    assertEquals(emptyList(), panel.changes)
    assertFalse(panelShown())
  }

  @Test
  fun `in a right-to-left layout a swipe toward the right opens the sheet`() = runComposeUiTest {
    val panel = Panel(open = false)
    showModal(panel, LayoutDirection.Rtl)

    drag(towardRight = -0.6f, durationMillis = SLOW_MILLIS, fromShare = 0.9f)
    assertEquals(emptyList(), panel.changes, "a swipe toward its own edge keeps it closed")

    drag(towardRight = 0.6f, durationMillis = SLOW_MILLIS, fromShare = 0.1f)
    assertEquals(listOf(true), panel.changes)
  }

  private fun ComposeUiTest.showWithButtons(panel: Panel, paneWidth: Dp = Phone) {
    setContent {
      Box(Modifier.size(paneWidth, Tall)) {
        GlorianaTheme(WidthClass.of(paneWidth)) {
          ModalSidePanel(
            panel.modal(),
            panel = { listOf(FIRST_ROW, SECOND_ROW).forEach { FocusableRow(it) } },
            Modifier.fillMaxSize(),
          ) { FocusableRow(BEHIND) }
        }
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.pressTab() {
    onRoot().performKeyInput { pressKey(Key.Tab) }
    waitForIdle()
  }

  private fun ComposeUiTest.focusedLabel(): String? =
    onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)
      ?.joinToString()

  @Test
  fun `a closed sheet's rows are neither in the semantics tree nor reached by Tab`() = runComposeUiTest {
    showWithButtons(Panel(open = false))

    repeat(3) {
      pressTab()
      assertEquals(BEHIND, focusedLabel())
    }
    onAllNodes(hasText(FIRST_ROW) or hasText(SECOND_ROW)).assertCountEquals(0)
  }

  @Test
  fun `opening the sheet moves focus into it and Tab stays inside, never reaching the screen behind the scrim`() =
    runComposeUiTest {
      val panel = Panel(open = false)
      showWithButtons(panel)
      pressTab()
      assertEquals(BEHIND, focusedLabel())

      panel.open = true
      waitForIdle()
      assertEquals(FIRST_ROW, focusedLabel())

      val reached = (1..4).map {
        pressTab()
        focusedLabel()
      }
      assertTrue(BEHIND !in reached, "Tab reached the screen behind: $reached")
      assertTrue(SECOND_ROW in reached, "Tab moves between the sheet's rows: $reached")
    }

  @Test
  fun `a sheet whose width rounds down to whole pixels leaves the semantics tree and focus once closed`() =
    runComposeUiTest {
      val panel = Panel(open = false)
      showWithButtons(panel, PaneWithFractionalSheet)
      panel.open = true
      waitForIdle()
      assertEquals(FIRST_ROW, focusedLabel())

      panel.open = false
      waitForIdle()

      onAllNodes(hasText(FIRST_ROW) or hasText(SECOND_ROW)).assertCountEquals(0)
      pressTab()
      assertEquals(BEHIND, focusedLabel())
    }
}

private const val FIRST_ROW = "First row"
private const val SECOND_ROW = "Second row"
private const val BEHIND = "Behind the sheet"

@Composable
private fun FocusableRow(label: String) {
  Text(label, Modifier.clickable {})
}
