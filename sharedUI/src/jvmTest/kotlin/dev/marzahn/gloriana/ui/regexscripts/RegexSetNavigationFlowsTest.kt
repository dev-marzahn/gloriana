package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_regex_set_empty
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.library_kind_regex
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.regex_add_replacement
import dev.marzahn.gloriana.ui.resources.regex_replacement_new
import dev.marzahn.gloriana.ui.resources.regex_runs_in_summaries
import dev.marzahn.gloriana.ui.resources.regex_summaries_only_line
import dev.marzahn.gloriana.ui.resources.regex_timing_display
import dev.marzahn.gloriana.ui.resources.regex_timing_send
import dev.marzahn.gloriana.ui.testing.BackInput
import dev.marzahn.gloriana.ui.testing.InstallBackInput
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.pressBack
import dev.marzahn.gloriana.ui.testing.tap
import dev.marzahn.gloriana.ui.testing.tapDestination
import dev.marzahn.gloriana.ui.testing.tapScrolled
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.waitFor
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val PHONE_WIDTH = 400.dp
private val PHONE_HEIGHT = 760.dp

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class RegexSetNavigationFlowsTest {
  private val backInput = BackInput()

  private fun ComposeUiTest.openRegexSets(library: LiveLibrary) {
    setContent {
      InstallBackInput(backInput)
      library.Show { Box(Modifier.size(PHONE_WIDTH, PHONE_HEIGHT)) { App() } }
    }
    tapDestination(Res.string.destination_library)
    tap(Res.string.library_kind_regex)
  }

  @Test
  fun editingNewReplacementOnNewSetKeepsPageInPlaceAndBackDoesNotRefocusName() = runComposeUiTest {
    LiveLibrary.use { live ->
      openRegexSets(live)
      tap(Res.string.create)
      tap(Res.string.create_regex_set_empty)
      waitFor(hasText(text(Res.string.not_saved_yet)))
      waitFor(hasSetTextAction() and isFocused())

      tapScrolled(Res.string.regex_add_replacement)
      waitFor(hasText(text(Res.string.regex_replacement_new)))

      val summaries = hasText(text(Res.string.regex_runs_in_summaries)) and hasClickAction()
      waitFor(summaries)
      onAllNodes(summaries).onFirst().performScrollTo()
      val topBeforeTap = onAllNodes(summaries).onFirst().getUnclippedBoundsInRoot().top
      onAllNodes(summaries).onFirst().performClick()
      waitForIdle()
      onAllNodes(summaries).onFirst().assertIsDisplayed()
      assertEquals(topBeforeTap, onAllNodes(summaries).onFirst().getUnclippedBoundsInRoot().top)

      pressBack(backInput)
      waitFor(hasText(text(Res.string.regex_add_replacement)))
      waitFor(hasText(text(Res.string.regex_summaries_only_line)))
      assertTrue(onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isEmpty())
    }
  }

  @Test
  fun editingNewReplacementFieldsKeepsFocusAndScrollOnSavedSet() = runComposeUiTest {
    LiveLibrary.use { live ->
      val savedSet = RegexSet(Uuid.random(), "Saved formatting", emptyList())
      runBlocking { live.koin.get<RegexSetRepository>().save(savedSet) }
      openRegexSets(live)
      tap(hasText("Saved formatting") and hasClickAction())
      waitFor(hasText(text(Res.string.regex_add_replacement)))

      tapScrolled(Res.string.regex_add_replacement)
      waitFor(hasText(text(Res.string.regex_replacement_new)))

      val timingField = hasText(text(Res.string.regex_timing_display)) and hasClickAction()
      waitFor(timingField)
      onAllNodes(timingField).onFirst().performScrollTo()
      val timingTopBefore = onAllNodes(timingField).onFirst().getUnclippedBoundsInRoot().top
      onAllNodes(timingField).onFirst().performClick()
      tap(Res.string.regex_timing_send)
      waitForIdle()
      val sendField = hasText(text(Res.string.regex_timing_send)) and hasClickAction()
      onAllNodes(sendField).onFirst().assertIsDisplayed()
      assertEquals(timingTopBefore, onAllNodes(sendField).onFirst().getUnclippedBoundsInRoot().top)

      val onSwitch = isToggleable()
      waitFor(onSwitch)
      onAllNodes(onSwitch).onFirst().performScrollTo()
      val onTopBefore = onAllNodes(onSwitch).onFirst().getUnclippedBoundsInRoot().top
      onAllNodes(onSwitch).onFirst().performClick()
      waitForIdle()
      onAllNodes(onSwitch).onFirst().assertIsDisplayed()
      assertEquals(onTopBefore, onAllNodes(onSwitch).onFirst().getUnclippedBoundsInRoot().top)

      onAllNodes(hasSetTextAction())[0].performScrollTo()
      val nameTopBefore = onAllNodes(hasSetTextAction())[0].getUnclippedBoundsInRoot().top
      onAllNodes(hasSetTextAction())[0].performClick()
      onAllNodes(hasSetTextAction())[0].performTextInput("Trim")
      waitForIdle()
      val focusedName = hasSetTextAction() and hasText("Trim") and isFocused()
      assertEquals(1, onAllNodes(focusedName).fetchSemanticsNodes().size)
      assertEquals(nameTopBefore, onAllNodes(focusedName).onFirst().getUnclippedBoundsInRoot().top)

      onAllNodes(hasSetTextAction())[1].performScrollTo()
      val findTopBefore = onAllNodes(hasSetTextAction())[1].getUnclippedBoundsInRoot().top
      onAllNodes(hasSetTextAction())[1].performClick()
      onAllNodes(hasSetTextAction())[1].performTextInput("/a/g")
      waitForIdle()
      val focusedFind = hasSetTextAction() and hasText("/a/g") and isFocused()
      assertEquals(1, onAllNodes(focusedFind).fetchSemanticsNodes().size)
      assertEquals(findTopBefore, onAllNodes(focusedFind).onFirst().getUnclippedBoundsInRoot().top)

      pressBack(backInput)
      waitFor(hasText(text(Res.string.regex_add_replacement)))
      waitFor(hasText("Trim"))
      assertTrue(onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isEmpty())
    }
  }
}
