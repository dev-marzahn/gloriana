package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SegmentedControlTest {
  private val segments = (1..8).map { Segment(it, "Segment number $it") }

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
    val track = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
      .fetchSemanticsNode().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
    assertTrue(checkNotNull(track).value() > 0f)
  }
}
