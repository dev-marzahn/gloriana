package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val TallBodyHeight = 650.dp
private const val TOP_LABEL = "Top item"
private const val FOOTER_LABEL = "Pinned footer"

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3Api::class)
class SheetsTest {
  @HeavyUi
  @Test
  fun defaultSheetOpensExpandedAndDismissesDirectly() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      var dismissed = false
      setContent {
        GlorianaTheme(widthClass = WidthClass.of(SheetPhoneWidth)) {
          GlorianaSheet(onDismiss = { dismissed = true }) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
              Box(Modifier.fillMaxWidth().height(TallBodyHeight)) {
                Text(TOP_LABEL)
              }
            }
            Text(FOOTER_LABEL)
          }
        }
      }
      waitForIdle()

      onNodeWithText(TOP_LABEL).assertExpandedIn(SheetPhoneViewportHeight)
      val footerBounds = onNodeWithText(FOOTER_LABEL).assertIsDisplayed().getBoundsInRoot()
      assertTrue(footerBounds.bottom <= SheetPhoneViewportHeight, "Footer should be inside viewport, got $footerBounds")

      dismissByDrag(onNodeWithText(TOP_LABEL), SheetPhoneViewportHeight)
      assertTrue(dismissed, "Default sheet should dismiss directly without a partial stop")
    }

  @HeavyUi
  @Test
  fun partiallyExpandedSheetStartsHalfOpenExpandsCollapsesAndDismisses() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      var dismissed = false
      setContent {
        GlorianaTheme(widthClass = WidthClass.of(SheetPhoneWidth)) {
          GlorianaSheet(onDismiss = { dismissed = true }, rest = SheetRest.Partial) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
              Box(Modifier.fillMaxWidth().height(TallBodyHeight)) {
                Text(TOP_LABEL)
              }
            }
            Text(FOOTER_LABEL)
          }
        }
      }
      waitForIdle()

      onNodeWithText(TOP_LABEL).assertPartialIn(SheetPhoneViewportHeight)
      val partialFooter = onNodeWithText(FOOTER_LABEL).assertIsDisplayed().getBoundsInRoot()
      assertTrue(
        partialFooter.bottom <= SheetPhoneViewportHeight,
        "Footer must stay visible while partial, got $partialFooter",
      )

      expandByDrag(onNodeWithText(TOP_LABEL), SheetPhoneViewportHeight)
      onNodeWithText(TOP_LABEL).assertExpandedIn(SheetPhoneViewportHeight)
      assertFalse(dismissed, "Expanding should not dismiss")

      collapseByDrag(onNodeWithText(TOP_LABEL), SheetPhoneViewportHeight)
      onNodeWithText(TOP_LABEL).assertPartialIn(SheetPhoneViewportHeight)
      assertFalse(dismissed, "Collapsing from expanded should stop at partial, not dismiss")

      dismissByDrag(onNodeWithText(TOP_LABEL), SheetPhoneViewportHeight)
      assertTrue(dismissed, "Dragging down from partial should dismiss")
    }

  @HeavyUi
  @Test
  fun partiallyExpandedSheetNeverOpensLargerThanRestingHeightWhenContentGrows() =
    assertPartiallyExpandedOpeningHeight {
      var loaded by remember { mutableStateOf(false) }
      LaunchedEffect(Unit) {
        delay(16L)
        loaded = true
      }
      if (loaded) TallBodyHeight else 120.dp
    }

  @HeavyUi
  @Test
  fun partiallyExpandedSheetNeverOpensLargerThanRestingHeightWhenAlreadyTall() =
    assertPartiallyExpandedOpeningHeight { TallBodyHeight }

  @Test
  fun cancelledPartialExpandDuringOpeningStillSettlesPhase() = runTest {
    val state = PartialSheetState(initialOffset = 400f, rest = SheetRest.Partial)
    state.onSnapshot(
      SheetOpeningSnapshot(
        hasPartial = false,
        current = SheetValue.Hidden,
        target = SheetValue.Expanded,
        animating = true,
      ),
    ) {}
    assertEquals(PartialOpeningPhase.RedirectToPartial, state.phase)

    val partialStarted = CompletableDeferred<Unit>()
    val redirectJob = launch {
      state.onSnapshot(
        SheetOpeningSnapshot(
          hasPartial = true,
          current = SheetValue.Expanded,
          target = SheetValue.Expanded,
          animating = false,
        ),
      ) {
        partialStarted.complete(Unit)
        CompletableDeferred<Unit>().await()
      }
    }
    partialStarted.await()
    assertEquals(PartialOpeningPhase.RedirectToPartial, state.phase)

    redirectJob.cancel()
    redirectJob.join()
    assertEquals(PartialOpeningPhase.Settled, state.phase)
  }

  @HeavyUi
  @Test
  fun draggingSheetDuringOpeningFramesStillAllowsFullExpansion() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      mainClock.autoAdvance = false
      var loaded by mutableStateOf(false)
      setContent {
        GlorianaTheme(widthClass = WidthClass.of(SheetPhoneWidth)) {
          GlorianaSheet(onDismiss = {}, rest = SheetRest.Partial) {
            Text(TOP_LABEL)
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
              Box(Modifier.fillMaxWidth().height(if (loaded) TallBodyHeight else 120.dp))
            }
            Text(FOOTER_LABEL)
          }
        }
      }

      repeat(6) { mainClock.advanceTimeByFrame() }
      loaded = true
      repeat(2) { mainClock.advanceTimeByFrame() }
      onNodeWithText(TOP_LABEL).performTouchInput {
        swipeUp(startY = centerY, endY = centerY - 250f, durationMillis = 120L)
      }
      mainClock.autoAdvance = true
      waitForIdle()

      expandByDrag(onNodeWithText(TOP_LABEL), SheetPhoneViewportHeight)
      onNodeWithText(TOP_LABEL).assertExpandedIn(SheetPhoneViewportHeight)
    }

  @HeavyUi
  @Test
  fun heldPartialSheetKeepsSteadyTopWhenContentGrowsAndShrinks() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      var bodyHeight by mutableStateOf(120.dp)
      var dismissed = false
      mainClock.autoAdvance = false
      setContent {
        GlorianaTheme(widthClass = WidthClass.of(SheetPhoneWidth)) {
          GlorianaSheet(onDismiss = { dismissed = true }, rest = SheetRest.HeldPartial) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
              Box(Modifier.fillMaxWidth().height(bodyHeight)) {
                Text(TOP_LABEL)
              }
            }
            Text(FOOTER_LABEL)
          }
        }
      }

      val openingTops = sampleTopsDuringOpening(TOP_LABEL)
      val restingTop = onNodeWithText(TOP_LABEL).assertPartialIn(SheetPhoneViewportHeight).top
      assertMonotonicWithoutOvershoot(openingTops, restingTop)
      val shortFooterBottom = onNodeWithText(FOOTER_LABEL).assertIsDisplayed().getBoundsInRoot().bottom
      assertTrue(
        shortFooterBottom >= SheetPhoneViewportHeight - 40.dp,
        "Held sheet should pin footer to the bottom when content is short, got bottom=$shortFooterBottom",
      )

      bodyHeight = TallBodyHeight
      waitForIdle()
      assertTopSteady(restingTop, onNodeWithText(TOP_LABEL).getBoundsInRoot().top, "after content grew tall")

      bodyHeight = 80.dp
      waitForIdle()
      assertTopSteady(restingTop, onNodeWithText(TOP_LABEL).getBoundsInRoot().top, "after content shrank short")
      val shrunkFooterBottom = onNodeWithText(FOOTER_LABEL).assertIsDisplayed().getBoundsInRoot().bottom
      assertTrue(
        shrunkFooterBottom >= SheetPhoneViewportHeight - 40.dp,
        "Held sheet should keep footer pinned after shrinking, got bottom=$shrunkFooterBottom",
      )

      bodyHeight = TallBodyHeight
      waitForIdle()
      expandByDrag(onNodeWithText(TOP_LABEL), SheetPhoneViewportHeight)
      onNodeWithText(TOP_LABEL).assertExpandedIn(SheetPhoneViewportHeight)
      assertFalse(dismissed, "Expanding should not dismiss")

      collapseByDrag(onNodeWithText(TOP_LABEL), SheetPhoneViewportHeight)
      onNodeWithText(TOP_LABEL).assertPartialIn(SheetPhoneViewportHeight)
      dismissByDrag(onNodeWithText(TOP_LABEL), SheetPhoneViewportHeight)
      assertTrue(dismissed, "Dragging down from partial should dismiss")
    }

  @Test
  fun openingLayoutWithBottomInsetBoundsHeldPartialAndKeepsPartialUnchanged() {
    val constraints = Constraints(minWidth = 0, maxWidth = 400, minHeight = 0, maxHeight = 800)
    val geometry = SheetGeometry(
      viewportHeight = 800,
      topInset = 0,
      bottomInset = 48,
      dragHandleHeight = 48,
    )
    val expectedThreshold = geometry.viewportHeight / 2 - geometry.dragHandleHeight + 1

    val heldPlan = PartialSheetState(geometry.viewportHeight / 2f, SheetRest.HeldPartial).layoutFor(
      hasPartial = false,
      sheetOffset = { 0f },
      constraints = constraints,
      geometry = geometry,
      naturalHeight = { 120 },
    )
    val expectedHeldVisible =
      geometry.viewportHeight - geometry.bottomInset - geometry.viewportHeight / 2 - geometry.dragHandleHeight
    assertEquals(
      PartialSheetLayout.Bounded(
        measureMinHeight = expectedHeldVisible,
        measureMaxHeight = expectedHeldVisible,
        layoutHeight = expectedThreshold,
        openingGuardInset = 0,
      ),
      heldPlan,
    )

    val partialPlan = PartialSheetState(geometry.viewportHeight / 2f, SheetRest.Partial).layoutFor(
      hasPartial = false,
      sheetOffset = { 0f },
      constraints = constraints,
      geometry = geometry,
      naturalHeight = { 600 },
    )
    assertEquals(
      PartialSheetLayout.Bounded(
        measureMinHeight = 0,
        measureMaxHeight = expectedThreshold,
        layoutHeight = expectedThreshold,
        openingGuardInset = 0,
      ),
      partialPlan,
    )
  }

  @Test
  fun contentTopClampsRoundedOffsetToTopInset() {
    assertEquals(60, contentTop(offset = 12.4f, topInset = 60))
    assertEquals(60, contentTop(offset = 59.6f, topInset = 60))
    assertEquals(60, contentTop(offset = 60f, topInset = 60))
    assertEquals(61, contentTop(offset = 60.6f, topInset = 60))
    assertEquals(180, contentTop(offset = 180.4f, topInset = 60))
  }

  @Test
  fun settledLayoutAcrossTopInsetKeepsFooterAlignedAboveBottomInset() {
    val geometry = SheetGeometry(
      viewportHeight = 1000,
      topInset = 60,
      bottomInset = 48,
      dragHandleHeight = 48,
    )
    val expectedBottom = geometry.viewportHeight - geometry.bottomInset

    listOf(SheetRest.HeldPartial, SheetRest.Partial).forEach { rest ->
      val state = PartialSheetState(geometry.viewportHeight / 2f, rest).apply {
        phase = PartialOpeningPhase.Settled
      }
      listOf(0f, 10f, 30f, 50f, 60f, 180f, 500f).forEach { offset ->
        val effectiveTopInset = (geometry.topInset - offset).coerceAtLeast(0f).toInt()
        val maxContentHeight =
          geometry.viewportHeight - geometry.bottomInset - effectiveTopInset - geometry.dragHandleHeight
        val constraints = Constraints(minWidth = 0, maxWidth = 400, minHeight = 0, maxHeight = maxContentHeight)
        val plan = state.layoutFor(
          hasPartial = true,
          sheetOffset = { offset },
          constraints = constraints,
          geometry = geometry,
          naturalHeight = { maxContentHeight },
        ) as PartialSheetLayout.Bounded

        val contentTop = offset.toInt() + effectiveTopInset + geometry.dragHandleHeight
        val contentBottom = contentTop + plan.measureMaxHeight
        assertEquals(
          expectedBottom,
          contentBottom,
          "Expected $rest content bottom at $expectedBottom for offset=$offset, got $contentBottom ($plan)",
        )
        if (rest == SheetRest.HeldPartial) {
          assertEquals(
            plan.measureMaxHeight,
            plan.measureMinHeight,
            "HeldPartial must pin footer at offset=$offset",
          )
        }
      }
    }
  }

  private fun assertPartiallyExpandedOpeningHeight(bodyHeight: @Composable () -> Dp) =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      mainClock.autoAdvance = false
      setContent {
        val height = bodyHeight()
        GlorianaTheme(widthClass = WidthClass.of(SheetPhoneWidth)) {
          GlorianaSheet(onDismiss = {}, rest = SheetRest.Partial) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
              Box(Modifier.fillMaxWidth().height(height)) {
                Text(TOP_LABEL)
              }
            }
            Text(FOOTER_LABEL)
          }
        }
      }
      assertSheetNeverOpensLargerThanRestingHeight(TOP_LABEL)
    }
}
