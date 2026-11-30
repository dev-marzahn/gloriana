package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val TITLE = "Panel settings"
private const val CLOSE = "Close Panel settings"
private const val CONTENT = "Panel content"
private const val SLOW_MILLIS = 4_000L
private const val FLING_MILLIS = 40L
private const val DRAG_STEPS = 20
private const val FEW_EVENTS_GAP_MILLIS = 140L
private const val BRIEF_HOLD_MILLIS = 150L
private val Phone = 400.dp
private val Tall = 800.dp

@OptIn(ExperimentalTestApi::class)
class SidePanelTest {
  private class Panel {
    var open by mutableStateOf(true)
    var dismissed = 0
  }

  private fun ComposeUiTest.showModal(panel: Panel, direction: LayoutDirection = LayoutDirection.Ltr) {
    setContent {
      CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Box(Modifier.size(Phone, Tall)) {
          GlorianaTheme(WidthClass.of(Phone)) {
            ModalSidePanel(
              panel.open,
              SidePanelLabels(TITLE, CLOSE),
              onDismiss = {
                panel.dismissed++
                panel.open = false
              },
            ) { Text(CONTENT) }
          }
        }
      }
    }
    waitForIdle()
  }

  private fun sheet() = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, TITLE)

  private fun ComposeUiTest.sheetLeft(): Dp = onNode(sheet()).getUnclippedBoundsInRoot().left

  private fun ComposeUiTest.dragSheet(towardRight: Float, durationMillis: Long) {
    onNode(sheet()).performTouchInput {
      val start = Offset(if (towardRight > 0) width * 0.2f else width * 0.8f, height * 0.5f)
      val step = Offset(width * towardRight / DRAG_STEPS, 0f)
      down(start)
      repeat(DRAG_STEPS) {
        advanceEventTime(durationMillis / DRAG_STEPS)
        moveBy(step)
      }
      up()
    }
    waitForIdle()
  }

  private fun ComposeUiTest.swipeSheetInFewEvents(movedShare: Float, liftedShare: Float, beforeLiftMillis: Long) {
    onNode(sheet()).performTouchInput {
      down(Offset(width * 0.2f, height * 0.5f))
      advanceEventTime(FEW_EVENTS_GAP_MILLIS)
      moveBy(Offset(width * movedShare, 0f))
      advanceEventTime(beforeLiftMillis)
      updatePointerBy(0, Offset(width * liftedShare, 0f))
      up()
    }
    waitForIdle()
  }

  @Test
  fun `the sheet has its control's pane title and a dismiss action that closes it`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)

    onNode(sheet()).performSemanticsAction(SemanticsActions.Dismiss)

    assertEquals(1, panel.dismissed)
  }

  @Test
  fun `a tap on the scrim closes the sheet`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)

    onNodeWithContentDescription(CLOSE).performTouchInput { click(Offset(8f, height / 2f)) }

    assertEquals(1, panel.dismissed)
  }

  @Test
  fun `the scrim is labelled and clickable for screen readers but takes no focus`() = runComposeUiTest {
    showModal(Panel())

    val scrim = onNodeWithContentDescription(CLOSE).assertHasClickAction().fetchSemanticsNode()

    assertFalse(scrim.config.getOrElse(SemanticsProperties.Focused) { false })
    assertFalse(scrim.config.contains(SemanticsActions.RequestFocus), "the scrim can't be focused")
  }

  @Test
  fun `a slow drag past half the sheet's width toward its edge closes it`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)

    dragSheet(towardRight = 0.7f, SLOW_MILLIS)

    assertEquals(1, panel.dismissed)
    onNodeWithText(CONTENT).assertDoesNotExist()
  }

  @Test
  fun `reopened while it slides out after a swipe, the sheet comes back to rest`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)
    val resting = sheetLeft()
    mainClock.autoAdvance = false

    dragSheet(towardRight = 0.7f, SLOW_MILLIS)
    mainClock.advanceTimeUntil { panel.dismissed == 1 }
    repeat(3) { mainClock.advanceTimeByFrame() }
    panel.open = true
    mainClock.advanceTimeBy(SLOW_MILLIS)

    assertEquals(resting, sheetLeft())
  }

  @Test
  fun `a slow drag short of half the sheet's width settles back open`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)
    val resting = sheetLeft()

    dragSheet(towardRight = 0.3f, SLOW_MILLIS)

    assertEquals(0, panel.dismissed)
    assertEquals(resting, sheetLeft())
  }

  @Test
  fun `a short fling toward the edge closes the sheet`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)

    dragSheet(towardRight = 0.2f, FLING_MILLIS)

    assertEquals(1, panel.dismissed)
  }

  @Test
  fun `a short fast fling reported in a few touch events, the lift moving too, closes the sheet`() =
    runComposeUiTest {
      val panel = Panel()
      showModal(panel)

      swipeSheetInFewEvents(movedShare = 0.3f, liftedShare = 0.15f, beforeLiftMillis = FEW_EVENTS_GAP_MILLIS)

      assertEquals(1, panel.dismissed)
    }

  @Test
  fun `a fast fling reported only as a touch and a lift short of half the width closes the sheet`() =
    runComposeUiTest {
      val panel = Panel()
      showModal(panel)

      onNode(sheet()).performTouchInput {
        down(Offset(width * 0.2f, height * 0.5f))
        advanceEventTime(FEW_EVENTS_GAP_MILLIS)
        updatePointerBy(0, Offset(width * 0.45f, 0f))
        up()
      }
      waitForIdle()

      assertEquals(1, panel.dismissed)
    }

  @Test
  fun `a fast short drag held still briefly before the lift settles back open`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)
    val resting = sheetLeft()

    swipeSheetInFewEvents(movedShare = 0.3f, liftedShare = 0f, beforeLiftMillis = BRIEF_HOLD_MILLIS)

    assertEquals(0, panel.dismissed)
    assertEquals(resting, sheetLeft())
  }

  @Test
  fun `a drag away from the edge leaves the sheet where it rests`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel)
    val resting = sheetLeft()

    dragSheet(towardRight = -0.7f, SLOW_MILLIS)

    assertEquals(0, panel.dismissed)
    assertEquals(resting, sheetLeft())
  }

  @Test
  fun `in a right-to-left layout the sheet closes by a swipe toward the left`() = runComposeUiTest {
    val panel = Panel()
    showModal(panel, LayoutDirection.Rtl)

    dragSheet(towardRight = 0.7f, SLOW_MILLIS)
    assertEquals(0, panel.dismissed, "a swipe away from its edge keeps it open")

    dragSheet(towardRight = -0.7f, SLOW_MILLIS)
    assertEquals(1, panel.dismissed)
  }

  @Test
  fun `the sheet follows the finger while it is dragged`() = runComposeUiTest {
    showModal(Panel())
    val resting = sheetLeft()

    onNode(sheet()).performTouchInput {
      down(center)
      moveBy(Offset(width * 0.25f, 0f))
    }
    waitForIdle()

    assertTrue(sheetLeft() > resting, "the dragged sheet ${sheetLeft()} sits right of where it rests $resting")
  }
}
