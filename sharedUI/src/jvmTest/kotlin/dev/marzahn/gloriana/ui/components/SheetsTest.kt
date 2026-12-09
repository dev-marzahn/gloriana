package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val TallBodyHeight = 650.dp
private const val TOP_LABEL = "Top item"
private const val FOOTER_LABEL = "Pinned footer"

@OptIn(ExperimentalTestApi::class)
class SheetsTest {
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

  @Test
  fun partiallyExpandedSheetStartsHalfOpenExpandsCollapsesAndDismisses() =
    runSkikoComposeUiTest(Size(SheetPhoneWidth.value, SheetPhoneViewportHeight.value), Density(1f)) {
      var dismissed = false
      setContent {
        GlorianaTheme(widthClass = WidthClass.of(SheetPhoneWidth)) {
          GlorianaSheet(onDismiss = { dismissed = true }, partiallyExpanded = true) {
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
}
