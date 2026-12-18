package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.library_kind_characters
import dev.marzahn.gloriana.ui.resources.library_kind_lorebooks
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.library_kind_regex
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.StandInProcess
import org.jetbrains.compose.resources.getString
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private val PhoneWidth = 411.dp
private val NarrowPhoneWidth = 360.dp
private val ExpandedWidth = 1000.dp
private val PhoneHeight = 800.dp
private const val WAIT_MILLIS = 10_000L
private const val PHONE = "phone"
private const val FRAMES = 25

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
@HeavyUi
class LibraryKindPickerTest {
  @Test
  fun theKindPickerScrollsToThePhoneEdgeWithGutterAtStartAndEnd() = runComposeUiTest {
    LiveLibrary.use { library ->
      setContent {
        library.Show {
          Box(Modifier.size(PhoneWidth, PhoneHeight).testTag(PHONE)) {
            GlorianaApp(
              koinEntryProvider(),
              escapeKey = EscapeKey(),
              navigator = rememberShellNavigator(Destination.Library),
            )
          }
        }
      }
      val characters = getString(Res.string.library_kind_characters)
      val regex = getString(Res.string.library_kind_regex)
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText(characters)).fetchSemanticsNodes().isNotEmpty() }
      waitForIdle()

      val kindPicker = SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
        hasAnyDescendant(hasText(characters))
      val viewport = onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and
          hasAnyDescendant(hasText(characters)),
      ).getBoundsInRoot()
      val screen = onNodeWithTag(PHONE).getBoundsInRoot()
      assertEquals(screen.left, viewport.left)
      assertEquals(screen.right, viewport.right)

      val startTrack = onNode(kindPicker).getBoundsInRoot()
      assertEquals(16.dp, startTrack.left - screen.left)
      assertEquals(screen.right, startTrack.right)

      onNode(tab(regex)).performClick()
      waitForIdle()

      val endTrack = onNode(kindPicker).getBoundsInRoot()
      assertEquals(screen.left, endTrack.left)
      assertEquals(16.dp, screen.right - endTrack.right)
    }
  }

  @Test
  fun inTheWorkbenchListPaneTheKindPickerUsesTwelveDpEdgePadding() = runComposeUiTest {
    LiveLibrary.use { library ->
      setContent {
        library.Show {
          Box(Modifier.size(ExpandedWidth, PhoneHeight).testTag(PHONE)) {
            GlorianaApp(
              koinEntryProvider(),
              escapeKey = EscapeKey(),
              navigator = rememberShellNavigator(Destination.Library),
            )
          }
        }
      }
      val characters = getString(Res.string.library_kind_characters)
      val presets = getString(Res.string.library_kind_presets)
      val regex = getString(Res.string.library_kind_regex)
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText(characters)).fetchSemanticsNodes().isNotEmpty() }
      waitForIdle()

      val kindPicker = SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
        hasAnyDescendant(hasText(characters))
      val viewport = onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and
          hasAnyDescendant(hasText(characters)),
      ).getBoundsInRoot()
      val startTrack = onNode(kindPicker).getBoundsInRoot()
      assertEquals(12.dp, startTrack.left - viewport.left)
      assertEquals(viewport.right, startTrack.right)

      onNode(tab(presets)).performClick()
      waitForIdle()
      onNode(tab(regex)).performClick()
      waitForIdle()

      val endTrack = onNode(kindPicker).getBoundsInRoot()
      assertEquals(viewport.left, endTrack.left)
      assertEquals(12.dp, viewport.right - endTrack.right)
    }
  }

  @Test
  fun switchingLibraryKindsKeepsTheStripScrollAndNeverJumpsBackToTheFirstTab() = runComposeUiTest {
    LiveLibrary.use { library ->
      setContent {
        library.Show {
          Box(Modifier.size(NarrowPhoneWidth, PhoneHeight).testTag(PHONE)) {
            GlorianaApp(
              koinEntryProvider(),
              escapeKey = EscapeKey(),
              navigator = rememberShellNavigator(Destination.Library),
            )
          }
        }
      }
      val characters = getString(Res.string.library_kind_characters)
      val lorebooks = getString(Res.string.library_kind_lorebooks)
      val presets = getString(Res.string.library_kind_presets)
      val regex = getString(Res.string.library_kind_regex)
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText(characters)).fetchSemanticsNodes().isNotEmpty() }
      waitForIdle()

      val maxScroll = kindPickerScroll(characters).maxValue()
      assertTrue(maxScroll > 0f, "Expected Library kind picker to scroll at $NarrowPhoneWidth")
      assertEquals(0f, kindPickerScroll(characters).value())

      onNode(tab(lorebooks)).performClick()
      waitForIdle()
      assertEquals(0f, kindPickerScroll(characters).value())

      onNode(tab(presets)).performClick()
      waitForIdle()
      val afterPresets = kindPickerScroll(characters).value()
      assertTrue(afterPresets > 0f, "Expected Presets to scroll the strip, got $afterPresets")

      mainClock.autoAdvance = false
      onNode(tab(regex)).performClick()
      stepFrames(characters) { current, previous ->
        assertTrue(current >= previous - 0.5f, "Strip jumped backward to Regex sets: $previous -> $current")
      }
      assertEquals(maxScroll, kindPickerScroll(characters).value())

      onNode(tab(presets)).performClick()
      stepFrames(characters) { current, _ ->
        assertTrue(current > 0f, "Strip jumped back to the first tab on Regex sets -> Presets: $current")
      }

      onNode(tab(characters)).performClick()
      mainClock.advanceTimeByFrame()
      assertTrue(kindPickerScroll(characters).value() > 0f, "Expected smooth return to Characters")
      repeat(FRAMES) { mainClock.advanceTimeByFrame() }
      assertEquals(0f, kindPickerScroll(characters).value())
    }
  }

  @Test
  fun processRestorationBringsBackLibraryKindAndStripScroll() =
    runSkikoComposeUiTest(Size(NarrowPhoneWidth.value, PhoneHeight.value), Density(1f)) {
      LiveLibrary.use { library ->
        val process = StandInProcess(this, onRestart = { mainClock.autoAdvance = false })
        setContent {
          process.Running {
            library.Show {
              Box(Modifier.size(NarrowPhoneWidth, PhoneHeight).testTag(PHONE)) {
                GlorianaApp(
                  koinEntryProvider(),
                  escapeKey = EscapeKey(),
                  navigator = rememberShellNavigator(Destination.Library),
                )
              }
            }
          }
        }
        val characters = getString(Res.string.library_kind_characters)
        val lorebooks = getString(Res.string.library_kind_lorebooks)
        val presets = getString(Res.string.library_kind_presets)
        waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(hasText(characters)).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()

        onNode(tab(presets)).performClick()
        waitForIdle()
        val savedScroll = kindPickerScroll(characters).value()
        assertTrue(savedScroll > 0f, "Expected Presets to scroll the strip, got $savedScroll")
        onNode(tab(presets)).assertIsSelected()
        val savedPresetsBounds = onNode(tab(presets)).getBoundsInRoot()
        val pillColor = tabBackgroundColor(presets)
        val unselectedColor = tabBackgroundColor(lorebooks)
        assertFalse(pillColor.isCloseTo(unselectedColor), "Expected raised pill colour to differ from unselected tab")

        process.killAndReopen()
        waitUntil(timeoutMillis = WAIT_MILLIS) {
          if (onAllNodes(hasText(characters)).fetchSemanticsNodes().isNotEmpty()) {
            true
          } else {
            mainClock.advanceTimeByFrame()
            false
          }
        }

        onNode(tab(presets)).assertIsSelected()
        assertEquals(savedScroll, kindPickerScroll(characters).value())
        val restoredPresetsBounds = onNode(tab(presets)).getBoundsInRoot()
        assertEquals(savedPresetsBounds, restoredPresetsBounds)
        val restoredPillColor = tabBackgroundColor(presets)
        assertTrue(
          restoredPillColor.isCloseTo(pillColor),
          "Expected pill on Presets on the first restored frame ($pillColor), got $restoredPillColor",
        )
        stepFrames(characters) { current, _ ->
          assertEquals(savedScroll, current, "Restored strip jumped from $savedScroll to $current")
        }
      }
    }

  private fun ComposeUiTest.tabBackgroundColor(label: String): Color {
    val bounds = onNode(tab(label)).getBoundsInRoot()
    val probeX = (bounds.left.value + 4f).roundToInt()
    val probeY = ((bounds.top.value + bounds.bottom.value) / 2f).roundToInt()
    return onRoot().captureToImage().toPixelMap()[probeX, probeY]
  }

  private fun Color.isCloseTo(other: Color): Boolean =
    abs(red - other.red) < 0.04f &&
      abs(green - other.green) < 0.04f &&
      abs(blue - other.blue) < 0.04f &&
      abs(alpha - other.alpha) < 0.04f

  private fun ComposeUiTest.stepFrames(anyTabLabel: String, check: (current: Float, previous: Float) -> Unit) {
    var previous = kindPickerScroll(anyTabLabel).value()
    repeat(FRAMES) {
      mainClock.advanceTimeByFrame()
      val current = kindPickerScroll(anyTabLabel).value()
      check(current, previous)
      previous = current
    }
  }

  private fun tab(label: String): SemanticsMatcher =
    hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

  private fun ComposeUiTest.kindPickerScroll(anyTabLabel: String) = assertNotNull(
    onNode(
      SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and
        hasAnyDescendant(hasText(anyTabLabel)),
    ).fetchSemanticsNode().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange),
  )
}
