package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val PhoneColumn = 379.dp

@OptIn(ExperimentalTestApi::class)
class SegmentedControlTest {
  private val segments = (1..8).map { Segment(it, "Segment number $it") }
  private val kinds = listOf("Characters", "Personas", "Lorebooks", "Presets").map { Segment(it, it) }

  @Test
  fun aControlBelowTheFoldLeavesItsPageWhereItWasAndShowsItsChosenSegmentInItsOwnTrack() = runComposeUiTest {
    val page = ScrollState(0)
    setContent {
      GlorianaTheme(WidthClass.of(300.dp)) {
        Column(Modifier.size(300.dp, 400.dp).verticalScroll(page)) {
          Spacer(Modifier.height(1200.dp))
          SegmentedControl(segments, selected = 8, onSelect = {})
        }
      }
    }
    waitForIdle()

    assertEquals(0, page.value)
    assertTrue(trackScroll().value() > 0f)
  }

  @Test
  fun labelsThatFitSpreadTheTrackAcrossTheColumn() = runComposeUiTest {
    showFillingWhereItFits(kinds)

    val track = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).getBoundsInRoot()
    val column = onRoot().getBoundsInRoot()
    assertEquals(track.left - column.left, column.right - track.right)
    assertEquals(0f, trackScroll().maxValue())
  }

  @Test
  fun labelsThatDoNotFitStillScrollSideways() = runComposeUiTest {
    showFillingWhereItFits(segments)

    assertTrue(trackScroll().maxValue() > 0f)
  }

  @Test
  fun spreadWidthsFillTheLeastWidthAndKeepWiderLabelsWider() {
    assertEquals(listOf(25, 25, 25, 25), spreadWidths(listOf(10, 20, 15, 5), 100))
    assertEquals(listOf(70, 30), spreadWidths(listOf(60, 20), 100))
    assertEquals(listOf(33, 33, 34), spreadWidths(listOf(1, 1, 1), 100))
    assertEquals(listOf(80, 90), spreadWidths(listOf(80, 90), 100))
  }

  private fun <T> ComposeUiTest.showFillingWhereItFits(shown: List<Segment<T>>) {
    setContent {
      GlorianaTheme(WidthClass.of(PhoneColumn)) {
        Box(Modifier.width(PhoneColumn)) {
          SegmentedControl(shown, shown.first().value, {}, width = SegmentWidth.FillingWhereItFits)
        }
      }
    }
    waitForIdle()
  }

  private fun ComposeUiTest.trackScroll() = checkNotNull(
    onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
      .fetchSemanticsNode().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange),
  )
}
