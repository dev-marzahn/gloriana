package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.navigation3.runtime.NavEntry
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lists.rememberScrollViewport
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.LocalDetailColumnInset
import dev.marzahn.gloriana.ui.navigation.LocalSafeArea
import dev.marzahn.gloriana.ui.navigation.PINNED_HEADER_SEPARATOR_TAG
import dev.marzahn.gloriana.ui.navigation.Shell
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_hub
import dev.marzahn.gloriana.ui.setup.SetupGate
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.testing.backTo
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val PhoneWidth = 400.dp

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class DetailPagePinnedTopTest {
  private fun ComposeUiTest.focusedText(): String? =
    onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)
      ?.joinToString()

  private fun ComposeUiTest.pageTop() = onRoot().getBoundsInRoot().top

  @Test
  fun backRowAndActionsRowStayPinnedAtFullTouchHeightWhenScrolledOnCompact() = runComposeUiTest {
    lateinit var viewport: ScrollViewport
    setContent {
      GlorianaTheme(WidthClass.of(PhoneWidth)) {
        Box(Modifier.size(PhoneWidth, 800.dp)) {
          viewport = rememberScrollViewport()
          DetailPage(
            back = PageBack("Settings", onBack = {}),
            viewport = viewport,
            header = { Spacer(Modifier.height(80.dp)) },
            headerActions = { GlorianaButton("More", onClick = {}) },
            pinnedActions = PinnedActions {
              SaveButton(saving = false, enabled = true, onSave = {})
              GlorianaButton("Test", onClick = {})
            },
          ) {
            Text("First field")
            Spacer(Modifier.height(1400.dp))
            Text("Bottom field")
          }
        }
      }
    }
    waitForIdle()

    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
    val restActionsTop = onNodeWithTag(DETAIL_PINNED_ACTIONS_TAG).getBoundsInRoot().top

    runBlocking { viewport.scroll.scrollTo(400) }
    waitForIdle()

    val back = onNode(backTo("Settings")).getBoundsInRoot()
    val actions = onNodeWithTag(DETAIL_PINNED_ACTIONS_TAG).getBoundsInRoot()
    val separator = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed().getBoundsInRoot()
    val more = onNodeWithText("More").assertIsDisplayed().getBoundsInRoot()
    assertEquals(back.top + back.bottom, more.top + more.bottom)
    assertTrue(more.left >= back.right)
    assertEquals(pageTop(), back.top)
    assertTrue(actions.top < restActionsTop, "actions rested at $restActionsTop and stuck at ${actions.top}")
    assertEquals(back.bottom, actions.top, "the stuck actions follow the back row")
    assertTrue(back.height >= PlatformMinimumTouchTarget, "back row $back is too small to touch")
    assertTrue(actions.height >= PlatformMinimumTouchTarget, "actions row $actions is too small to touch")
    assertTrue(separator.top >= actions.bottom, "the separator $separator crosses the actions $actions")
    assertEquals(PhoneWidth, separator.width)
    assertTrue(viewport.topInset > 0, "edge-scroll top inset should match the stuck block")

    runBlocking { viewport.scroll.scrollTo(0) }
    waitForIdle()
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
    assertEquals(restActionsTop, onNodeWithTag(DETAIL_PINNED_ACTIONS_TAG).getBoundsInRoot().top)
  }

  @Test
  fun expandedDetailPanePinsActionsAndSpansSeparatorPastTheColumn() {
    BackButtonShown.entries.forEach { shown ->
      runComposeUiTest {
        lateinit var viewport: ScrollViewport
        val paneWidth = 1000.dp
        setContent {
          GlorianaTheme(WidthClass.Expanded) {
            CompositionLocalProvider(LocalDetailColumnInset provides 150.dp) {
              Box(Modifier.size(paneWidth, 800.dp)) {
                viewport = rememberScrollViewport()
                DetailPage(
                  back = PageBack("Settings", onBack = {}, shown = shown),
                  viewport = viewport,
                  header = { Spacer(Modifier.height(80.dp)) },
                  headerActions = { GlorianaButton("More", onClick = {}) },
                  pinnedActions = PinnedActions {
                    SaveButton(saving = false, enabled = true, onSave = {})
                    GlorianaButton("Test", onClick = {})
                  },
                ) {
                  Spacer(Modifier.height(1400.dp))
                }
              }
            }
          }
        }
        waitForIdle()

        runBlocking { viewport.scroll.scrollTo(400) }
        waitForIdle()

        val actions = onNodeWithTag(DETAIL_PINNED_ACTIONS_TAG).assertIsDisplayed().getBoundsInRoot()
        val separator = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed().getBoundsInRoot()
        val more = onNodeWithText("More").assertIsDisplayed().getBoundsInRoot()
        if (shown == BackButtonShown.OnEveryWidth) {
          assertTrue(more.bottom <= actions.top)
        } else {
          assertEquals(actions.top, more.top)
          assertTrue(more.left >= onNodeWithText("Test").getBoundsInRoot().right)
        }
        assertTrue(separator.top >= actions.bottom, "$shown: the separator $separator crosses the actions $actions")
        assertEquals(paneWidth, separator.width)
      }
    }
  }

  @Test
  fun actionsRowLeavesWithHeaderWhenBlockWouldExceedOneThirdOfHeight() = runComposeUiTest {
    lateinit var viewport: ScrollViewport
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Box(Modifier.size(260.dp, 360.dp)) {
          viewport = rememberScrollViewport()
          DetailPage(
            back = PageBack("Settings", onBack = {}),
            viewport = viewport,
            header = { Spacer(Modifier.height(80.dp)) },
            pinnedActions = PinnedActions {
              GlorianaButton("Save changes now", onClick = {})
              GlorianaButton("Start a new chat", onClick = {})
            },
          ) {
            Spacer(Modifier.height(1000.dp))
          }
        }
      }
    }
    waitForIdle()

    runBlocking { viewport.scroll.scrollTo(300) }
    waitForIdle()

    val back = onNode(backTo("Settings")).getBoundsInRoot()
    val actions = onNodeWithTag(DETAIL_PINNED_ACTIONS_TAG).getBoundsInRoot()
    val separator = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed().getBoundsInRoot()
    assertEquals(pageTop(), back.top)
    assertTrue(actions.top < back.bottom, "wrapped actions exceeding 1/3 height must scroll away, got ${actions.top}")
    assertEquals(back.bottom, separator.top)
  }

  @Test
  fun aNoticeAppearingUnderStuckActionsScrollsBackIntoView() = runComposeUiTest {
    lateinit var viewport: ScrollViewport
    var notice by mutableStateOf<String?>(null)
    setContent {
      GlorianaTheme(WidthClass.Compact, reducedMotion = true) {
        Box(Modifier.size(PhoneWidth, 800.dp)) {
          viewport = rememberScrollViewport()
          DetailPage(
            back = PageBack("Settings", onBack = {}),
            viewport = viewport,
            header = { Spacer(Modifier.height(80.dp)) },
            pinnedActions = PinnedActions(noticeKey = notice) {
              SaveButton(saving = false, enabled = true, onSave = {})
            },
          ) {
            notice?.let { Text(it) }
            Spacer(Modifier.height(1400.dp))
          }
        }
      }
    }
    waitForIdle()

    runBlocking { viewport.scroll.scrollTo(600) }
    waitForIdle()
    val scrolledDown = viewport.scroll.value

    notice = "Test passed"
    waitForIdle()

    assertTrue(viewport.scroll.value < scrolledDown, "notice should scroll back into view: ${viewport.scroll.value}")
    val noticeTop = onNodeWithText("Test passed").getBoundsInRoot().top
    val separatorBottom = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).getBoundsInRoot().bottom
    assertTrue(noticeTop >= separatorBottom, "notice ($noticeTop) must sit clear under pinned block ($separatorBottom)")
  }

  @Test
  fun aPageWithoutActionsPinsItsBackRowAlone() = runComposeUiTest {
    lateinit var viewport: ScrollViewport
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Box(Modifier.size(PhoneWidth, 600.dp)) {
          viewport = rememberScrollViewport()
          DetailPage(back = PageBack("Settings", onBack = {}), viewport = viewport) {
            Spacer(Modifier.height(1200.dp))
          }
        }
      }
    }
    waitForIdle()

    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
    runBlocking { viewport.scroll.scrollTo(200) }
    waitForIdle()

    val back = onNode(backTo("Settings")).getBoundsInRoot()
    assertEquals(pageTop(), back.top)
    assertEquals(back.bottom, onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed().getBoundsInRoot().top)
  }

  @Test
  fun tabAndShiftTabKeepHeaderActionsFieldsOrderWhenSticking() = runComposeUiTest {
    val headerFocus = FocusRequester()
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Box(Modifier.size(PhoneWidth, 800.dp)) {
          DetailPage(
            back = PageBack("Settings", onBack = {}),
            header = { GlorianaButton("Header action", onClick = {}, Modifier.focusRequester(headerFocus)) },
            pinnedActions = PinnedActions {
              SaveButton(saving = false, enabled = true, onSave = {})
            },
          ) {
            GlorianaButton("First field", onClick = {})
            GlorianaButton("Last field", onClick = {})
          }
        }
      }
    }
    waitForIdle()

    runOnIdle { headerFocus.requestFocus() }
    waitForIdle()
    assertEquals("Header action", focusedText())

    onRoot().performKeyInput { pressKey(Key.Tab) }
    waitForIdle()
    assertEquals("Save", focusedText())

    onRoot().performKeyInput { pressKey(Key.Tab) }
    waitForIdle()
    assertEquals("First field", focusedText())

    onRoot().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
    waitForIdle()
    assertEquals("Save", focusedText())

    onRoot().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
    waitForIdle()
    assertEquals("Header action", focusedText())
  }

  @Test
  fun shiftTabRevealsNonStickingActionsRowInHeightCapFallback() = runComposeUiTest {
    lateinit var viewport: ScrollViewport
    val firstFieldFocus = FocusRequester()
    setContent {
      GlorianaTheme(WidthClass.Compact, reducedMotion = true) {
        Box(Modifier.size(260.dp, 360.dp)) {
          viewport = rememberScrollViewport()
          DetailPage(
            back = PageBack("Settings", onBack = {}),
            viewport = viewport,
            header = { Spacer(Modifier.height(80.dp)) },
            pinnedActions = PinnedActions {
              GlorianaButton("Save changes now", onClick = {})
              GlorianaButton("Start a new chat", onClick = {})
            },
          ) {
            Spacer(Modifier.height(140.dp))
            GlorianaButton("First field", onClick = {}, Modifier.focusRequester(firstFieldFocus))
            Spacer(Modifier.height(600.dp))
          }
        }
      }
    }
    waitForIdle()

    runBlocking { viewport.scroll.scrollTo(260) }
    waitForIdle()
    val backBottom = onNode(backTo("Settings")).getBoundsInRoot().bottom
    assertTrue(onNodeWithTag(DETAIL_PINNED_ACTIONS_TAG).getBoundsInRoot().bottom <= backBottom)

    runOnIdle { firstFieldFocus.requestFocus() }
    waitForIdle()
    onRoot().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
    waitForIdle()

    assertEquals("Start a new chat", focusedText())
    val revealed = onNodeWithText("Start a new chat").getBoundsInRoot()
    assertTrue(revealed.top >= backBottom, "non-sticking focused action must scroll into view, got ${revealed.top}")
  }

  @Test
  fun expandedOneThirdCapUsesWindowSafeAreaHeightThroughTheShell() = runComposeUiTest {
    lateinit var viewport: ScrollViewport
    lateinit var navigator: ShellNavigator
    val detailKey = PersonaRoute.Saved(Uuid.random())
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(0)) {
        GlorianaTheme(WidthClass.Expanded) {
          Box(Modifier.size(1000.dp, 360.dp)) {
            navigator = rememberShellNavigator(Destination.Settings)
            val listScroll = rememberLazyListState()
            val entries = Destination.entries.associateWith { destination ->
              navigator.stack(destination).map { key ->
                NavEntry(key, contentKey = key.toString()) {
                  if (key == detailKey) {
                    viewport = rememberScrollViewport()
                    DetailPage(
                      back = PageBack("All Personas", onBack = {}, shown = BackButtonShown.OnEveryWidth),
                      viewport = viewport,
                      header = { Spacer(Modifier.height(80.dp)) },
                      pinnedActions = PinnedActions {
                        SaveButton(saving = false, enabled = true, onSave = {})
                        GlorianaButton("Test", onClick = {})
                      },
                    ) {
                      Spacer(Modifier.height(1000.dp))
                    }
                  } else {
                    TopLevelScreen(
                      destination,
                      TopLevelContent.Items(
                        idle = EmptyBlock(Res.drawable.ic_hub, "Empty", "None"),
                        scroll = listScroll,
                        list = { Box(Modifier.fillMaxSize()) },
                      ),
                    )
                  }
                }
              }
            }
            Shell(navigator, entries, hasSystemBack = false, EscapeKey(), AppMessages(), SetupGate.Ended)
          }
        }
      }
    }
    runOnIdle { navigator.push(detailKey, Destination.Settings) }
    waitForIdle()

    runBlocking { viewport.scroll.scrollTo(300) }
    waitForIdle()

    val back = onNode(backTo("All Personas")).getBoundsInRoot()
    val actions = onNodeWithTag(DETAIL_PINNED_ACTIONS_TAG).getBoundsInRoot()
    assertTrue(actions.top >= back.bottom, "the actions $actions must stay stuck under the back row $back")
  }

  @Test
  fun expandedPageWithoutBackRowKeepsSeparatorOnPartialScrollAndUnsticking() = runComposeUiTest {
    lateinit var viewport: ScrollViewport
    setContent {
      GlorianaTheme(WidthClass.Expanded, reducedMotion = true) {
        CompositionLocalProvider(LocalDetailColumnInset provides 150.dp) {
          Box(Modifier.size(1000.dp, 800.dp)) {
            viewport = rememberScrollViewport()
            DetailPage(
              back = PageBack("Settings", onBack = {}, shown = BackButtonShown.BelowTheWorkbench),
              viewport = viewport,
              header = { Spacer(Modifier.height(120.dp)) },
              pinnedActions = PinnedActions {
                SaveButton(saving = false, enabled = true, onSave = {})
              },
            ) {
              Spacer(Modifier.height(1400.dp))
            }
          }
        }
      }
    }
    waitForIdle()

    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()

    runBlocking { viewport.scroll.scrollTo(20) }
    waitForIdle()
    val partial = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed().getBoundsInRoot()
    assertEquals(pageTop(), partial.top)

    runBlocking { viewport.scroll.scrollTo(400) }
    waitForIdle()
    val stuck = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed().getBoundsInRoot()
    val actions = onNodeWithTag(DETAIL_PINNED_ACTIONS_TAG).assertIsDisplayed().getBoundsInRoot()
    assertTrue(stuck.top >= actions.bottom, "the separator $stuck crosses the stuck actions $actions")

    runBlocking { viewport.scroll.scrollTo(20) }
    waitForIdle()
    val unstuck = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed().getBoundsInRoot()
    assertEquals(pageTop(), unstuck.top)

    runBlocking { viewport.scroll.scrollTo(0) }
    waitForIdle()
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
  }

  @Test
  fun actionsRowReservesItsHeightInTheSameLayoutPassOnFirstFrameAndWrap() = runComposeUiTest {
    var width by mutableStateOf(400.dp)
    val observedFieldTops = mutableListOf<Int>()
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Box(Modifier.size(width, 800.dp)) {
          DetailPage(
            back = PageBack("Settings", onBack = {}),
            header = { Spacer(Modifier.height(80.dp)) },
            pinnedActions = PinnedActions {
              GlorianaButton("Save changes now", onClick = {})
              GlorianaButton("Start a new chat", onClick = {})
            },
          ) {
            Text(
              "First field",
              Modifier.onGloballyPositioned { observedFieldTops += it.positionInRoot().y.roundToInt() },
            )
            Spacer(Modifier.height(1000.dp))
          }
        }
      }
    }
    waitForIdle()

    val singleLineTop = onNodeWithText("First field").getBoundsInRoot().top
    val density = onNodeWithText("First field").fetchSemanticsNode().layoutInfo.density
    val expectedSinglePx = with(density) { singleLineTop.roundToPx() }
    assertTrue(
      observedFieldTops.all { it == expectedSinglePx },
      "first frame jumped before reserving actions height: $observedFieldTops (expected $expectedSinglePx)",
    )

    observedFieldTops.clear()
    width = 220.dp
    waitForIdle()

    val wrappedTop = onNodeWithText("First field").getBoundsInRoot().top
    val expectedWrappedPx = with(density) { wrappedTop.roundToPx() }
    assertTrue(wrappedTop > singleLineTop, "shrinking width should wrap actions row: $singleLineTop -> $wrappedTop")
    assertTrue(
      observedFieldTops.all { it == expectedWrappedPx },
      "wrap transition jumped before reserving new height: $observedFieldTops (expected $expectedWrappedPx)",
    )
  }

  @Test
  fun wrappedActionsRowAtDoubleFontScaleSticksWholeWhenHeightAllows() = runComposeUiTest {
    lateinit var viewport: ScrollViewport
    setContent {
      val baseDensity = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 2f)) {
        GlorianaTheme(WidthClass.Compact) {
          Box(Modifier.size(360.dp, 800.dp)) {
            viewport = rememberScrollViewport()
            DetailPage(
              back = PageBack("Settings", onBack = {}),
              viewport = viewport,
              header = { Spacer(Modifier.height(80.dp)) },
              pinnedActions = PinnedActions {
                GlorianaButton("Save changes", onClick = {})
                GlorianaButton("Start a chat", onClick = {})
              },
            ) {
              Spacer(Modifier.height(1400.dp))
            }
          }
        }
      }
    }
    waitForIdle()

    runBlocking { viewport.scroll.scrollTo(400) }
    waitForIdle()

    val back = onNode(backTo("Settings")).assertIsDisplayed().getBoundsInRoot()
    val first = onNodeWithText("Save changes").assertIsDisplayed().getBoundsInRoot()
    val second = onNodeWithText("Start a chat").assertIsDisplayed().getBoundsInRoot()
    val separator = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed().getBoundsInRoot()
    assertTrue(first.top >= back.bottom, "first row ($first) must sit below back row ($back)")
    assertTrue(second.top >= first.bottom, "second wrapped row ($second) must sit below first ($first)")
    assertTrue(second.bottom <= separator.top, "wrapped row ($second) must stay inside pinned block ($separator)")
  }

  @Test
  fun focusingAFieldBehindStuckActionsScrollsItClearBelowTheBlock() = runComposeUiTest {
    lateinit var viewport: ScrollViewport
    val targetFocus = FocusRequester()
    setContent {
      GlorianaTheme(WidthClass.Compact, reducedMotion = true) {
        Box(Modifier.size(PhoneWidth, 800.dp)) {
          viewport = rememberScrollViewport()
          DetailPage(
            back = PageBack("Settings", onBack = {}),
            viewport = viewport,
            header = { Spacer(Modifier.height(80.dp)) },
            pinnedActions = PinnedActions {
              SaveButton(saving = false, enabled = true, onSave = {})
            },
          ) {
            Spacer(Modifier.height(40.dp))
            GlorianaButton("Target field", onClick = {}, Modifier.focusRequester(targetFocus))
            Spacer(Modifier.height(1400.dp))
          }
        }
      }
    }
    waitForIdle()

    runBlocking { viewport.scroll.scrollTo(260) }
    waitForIdle()
    val separatorBefore = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).getBoundsInRoot()
    assertTrue(
      onNodeWithText("Target field").getBoundsInRoot().top < separatorBefore.bottom,
      "precondition: target field sits behind the stuck block",
    )

    runOnIdle { targetFocus.requestFocus() }
    waitForIdle()

    onNodeWithText("Target field").assertIsFocused()
    val fieldAfter = onNodeWithText("Target field").getBoundsInRoot()
    val separatorAfter = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).getBoundsInRoot()
    assertTrue(
      fieldAfter.top >= separatorAfter.bottom,
      "focused field ($fieldAfter) must stop clear under pinned block ($separatorAfter)",
    )
  }

  @Test
  fun draggingFromBehindPinnedCoverStillScrollsWhileTappingHiddenContentDoesNotClick() = runComposeUiTest {
    lateinit var viewport: ScrollViewport
    var hiddenClicked = false
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Box(Modifier.size(PhoneWidth, 800.dp)) {
          viewport = rememberScrollViewport()
          DetailPage(
            back = PageBack("Settings", onBack = {}),
            viewport = viewport,
            header = { Spacer(Modifier.height(80.dp)) },
            pinnedActions = PinnedActions {
              SaveButton(saving = false, enabled = true, onSave = {})
            },
          ) {
            Spacer(Modifier.height(40.dp))
            GlorianaButton("Hidden action", onClick = { hiddenClicked = true }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(1400.dp))
          }
        }
      }
    }
    waitForIdle()

    runBlocking { viewport.scroll.scrollTo(220) }
    waitForIdle()
    val density = onRoot().fetchSemanticsNode().layoutInfo.density
    val hiddenBounds = onNodeWithText("Hidden action").getBoundsInRoot()
    val separatorBounds = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).getBoundsInRoot()
    assertTrue(
      hiddenBounds.top < separatorBounds.bottom,
      "precondition: hidden action ($hiddenBounds) must sit behind pinned cover ($separatorBounds)",
    )
    val probeX = with(density) { (PhoneWidth - 40.dp).toPx() }
    val probeY = with(density) { ((hiddenBounds.top + hiddenBounds.bottom) / 2).toPx() }

    onRoot().performTouchInput { click(Offset(probeX, probeY)) }
    waitForIdle()
    assertFalse(hiddenClicked, "tapping behind the pinned cover must not click hidden content")

    val scrollBeforeDrag = viewport.scroll.value
    onRoot().performTouchInput {
      swipe(
        start = Offset(probeX, probeY),
        end = Offset(probeX, probeY + with(density) { 180.dp.toPx() }),
      )
    }
    waitForIdle()
    assertTrue(
      viewport.scroll.value < scrollBeforeDrag,
      "dragging from behind the pinned cover must still scroll (${viewport.scroll.value} vs $scrollBeforeDrag)",
    )
  }
}
