package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.setup.SetupGate
import dev.marzahn.gloriana.ui.testing.BackInput
import dev.marzahn.gloriana.ui.testing.InstallBackInput
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ROWS = 40
private const val LAST_ROW = "Row 39"
private const val PAGE = "page"
private const val FRAMES = 60
private const val BAR_DIVIDER_AND_ROUNDING = 2f
private val PhoneWidth = 400.dp
private val PhoneHeight = 600.dp
private val isBar = SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)

private data object Page : NavKey

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ListPlaceOnReturnTest {
  private lateinit var back: BackInput
  private lateinit var navigator: ShellNavigator

  @Test
  fun aListAtItsEndStaysInPlaceOnEveryFrameOfTheWayBackFromAPage() = withAndWithoutMotion {
    val place = scrollToTheEnd()
    openThePage()

    runOnIdle { navigator.pop(Destination.Chats) }

    assertLastRowStaysAt(place)
  }

  @Test
  fun aListAtItsEndStaysInPlaceThroughACancelledBackGestureAndThenAFinishedOne() = withAndWithoutMotion {
    val place = scrollToTheEnd()
    openThePage()

    runOnIdle { back.start() }
    runOnIdle { back.progress(0.5f) }
    assertLastRowStaysAt(place)
    runOnIdle { back.cancel() }
    repeat(FRAMES) { mainClock.advanceTimeByFrame() }
    onNodeWithTag(PAGE).assertHeightIsEqualTo(PhoneHeight)

    runOnIdle { back.start() }
    runOnIdle { back.progress(0.5f) }
    assertLastRowStaysAt(place)
    runOnIdle { back.back() }
    assertLastRowStaysAt(place)
  }

  @Test
  fun anOpenPageGrowsAndShrinksWithTheSlidingBar() = runComposeUiTest {
    back = BackInput()
    showShell(reducedMotion = false)
    waitForIdle()
    mainClock.autoAdvance = false

    runOnIdle { navigator.push(Page) }
    assertPageEndsAtTheSlidingBar("Push")
    onNodeWithTag(PAGE).assertHeightIsEqualTo(PhoneHeight)

    runOnIdle { navigator.pop(Destination.Chats) }
    assertPageEndsAtTheSlidingBar("Back")
  }

  private fun withAndWithoutMotion(block: ComposeUiTest.() -> Unit) {
    for (reducedMotion in listOf(false, true)) {
      back = BackInput()
      runComposeUiTest {
        showShell(reducedMotion)
        block()
      }
    }
  }

  private fun ComposeUiTest.showShell(reducedMotion: Boolean) = setContent {
    InstallBackInput(back)
    navigator = rememberShellNavigator(Destination.Chats)
    GlorianaTheme(WidthClass.Compact, reducedMotion = reducedMotion) {
      WithoutSystemBars {
        Box(Modifier.size(PhoneWidth, PhoneHeight)) {
          Shell(navigator, entries(), hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
        }
      }
    }
  }

  @Composable
  private fun entries(): Map<Destination, List<NavEntry<NavKey>>> {
    val decorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>())
    return Destination.entries.associateWith { destination ->
      rememberDecoratedNavEntries(navigator.stack(destination), decorators) { key ->
        NavEntry(key, contentKey = key.toString()) {
          if (key == Page) Box(Modifier.fillMaxSize().testTag(PAGE)) else Rows()
        }
      }
    }
  }

  @Composable
  private fun Rows() {
    LazyColumn(Modifier.fillMaxSize()) {
      items(ROWS) { Text("Row $it", Modifier.height(56.dp)) }
    }
  }

  private fun ComposeUiTest.scrollToTheEnd(): Float {
    onNode(hasScrollToIndexAction()).performScrollToIndex(ROWS - 1)
    waitForIdle()
    return onNodeWithText(LAST_ROW).fetchSemanticsNode().positionInRoot.y
  }

  private fun ComposeUiTest.openThePage() {
    runOnIdle { navigator.push(Page) }
    waitForIdle()
    onNodeWithText(LAST_ROW).assertDoesNotExist()
    onNodeWithTag(PAGE).assertHeightIsEqualTo(PhoneHeight)
    mainClock.autoAdvance = false
  }

  private fun ComposeUiTest.assertPageEndsAtTheSlidingBar(direction: String) {
    var framesMidSlide = 0
    repeat(FRAMES) { frame ->
      mainClock.advanceTimeByFrame()
      val page = onAllNodesWithTag(PAGE).fetchSemanticsNodes().singleOrNull()
      val bar = onAllNodes(isBar).fetchSemanticsNodes().singleOrNull()
      if (page != null && bar != null) {
        val barTop = bar.positionInRoot.y.coerceAtMost(PhoneHeight.value)
        val pageBottom = page.positionInRoot.y + page.size.height
        assertEquals(barTop, pageBottom, BAR_DIVIDER_AND_ROUNDING, "$direction frame $frame")
        if (barTop > PhoneHeight.value - bar.size.height + 1 && barTop < PhoneHeight.value - 1) framesMidSlide++
      }
    }
    assertTrue(framesMidSlide > 0, "$direction never showed the page beside the bar mid-slide")
  }

  private fun ComposeUiTest.assertLastRowStaysAt(place: Float) {
    mainClock.advanceTimeUntil { onAllNodesWithText(LAST_ROW).fetchSemanticsNodes().isNotEmpty() }
    repeat(FRAMES) { frame ->
      assertEquals(place, onNodeWithText(LAST_ROW).fetchSemanticsNode().positionInRoot.y, "frame $frame")
      mainClock.advanceTimeByFrame()
    }
  }
}
