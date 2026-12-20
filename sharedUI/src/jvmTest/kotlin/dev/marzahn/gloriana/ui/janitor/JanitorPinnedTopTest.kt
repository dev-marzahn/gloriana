package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.janitor.JanitorList
import dev.marzahn.gloriana.logic.janitor.JanitorResult
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.logic.testing.LocalHttpStubServer
import dev.marzahn.gloriana.logic.testing.RecordedHttpRequest
import dev.marzahn.gloriana.logic.testing.StubHttpResponse
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.DetailMaxWidth
import dev.marzahn.gloriana.ui.navigation.LocalDetailColumnInset
import dev.marzahn.gloriana.ui.navigation.LocalSafeArea
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.WORKBENCH_DETAIL_PANE_TAG
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.all_characters
import dev.marzahn.gloriana.ui.resources.janitor_list_following
import dev.marzahn.gloriana.ui.resources.janitor_list_trending_24h
import dev.marzahn.gloriana.ui.resources.janitor_more
import dev.marzahn.gloriana.ui.resources.janitor_search_action
import dev.marzahn.gloriana.ui.resources.janitor_signed_in
import dev.marzahn.gloriana.ui.resources.janitor_signed_out
import dev.marzahn.gloriana.ui.resources.janitor_title
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class JanitorPinnedTopTest {
  @Test
  fun phoneWidthAtRestAndScrolledMatchesMockupBoundsAndHeading() = runComposeUiTest {
    LocalHttpStubServer(::manyItemsResponse).use { server ->
      LiveLibrary.use(extraModule = janitorTestModule(server.baseUrl)) { library ->
        val navigator = showJanitorLibrary(library, width = 400.dp, height = 760.dp)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForJanitorText("Trending24h 1")

        val titleText = getString(Res.string.janitor_title)
        val signedInText = getString(Res.string.janitor_signed_in)
        val barAtRest = onNodeWithTag(JANITOR_TOP_BAR_TAG).getBoundsInRoot()
        val headerAtRest = onNodeWithTag(JANITOR_PINNED_HEADER_TAG).getBoundsInRoot()
        assertRestingPhoneBounds(titleText, signedInText, barAtRest)

        swipeGridUp()

        assertScrolledPhoneBounds(titleText, signedInText, headerAtRest.height)

        onNode(hasScrollToIndexAction()).performTouchInput {
          swipeDown(startY = centerY, endY = centerY + 120f)
        }
        waitForIdle()
        assertTrue(onAllNodesWithText(signedInText).fetchSemanticsNodes().isEmpty())

        repeat(4) {
          onNode(hasScrollToIndexAction()).performTouchInput {
            swipeDown(startY = top + 40f, endY = bottom - 40f)
          }
          waitForIdle()
        }
        onNodeWithText(signedInText).assertIsDisplayed()
        val restoredTitleBounds = onNodeWithText(titleText).getBoundsInRoot()
        assertTrue(restoredTitleBounds.top >= barAtRest.bottom)
      }
    }
  }

  private suspend fun ComposeUiTest.assertRestingPhoneBounds(
    titleText: String,
    signedInText: String,
    barAtRest: androidx.compose.ui.unit.DpRect,
  ) {
    val bigTitleBounds = onNodeWithText(titleText).getBoundsInRoot()
    val signedInBounds = onNodeWithText(signedInText).getBoundsInRoot()
    val searchAtRest = onNode(hasSetTextAction()).getBoundsInRoot()
    val controlAtRest = onNodeWithTag(JANITOR_LIST_CONTROL_TAG).getBoundsInRoot()
    val gridAtRest = onNode(hasScrollToIndexAction()).getBoundsInRoot()

    assertEquals(0.dp, barAtRest.top)
    assertDpNear(48.dp, barAtRest.height, "bar height at rest")
    assertTrue(bigTitleBounds.top >= barAtRest.bottom)
    assertTrue(signedInBounds.top >= bigTitleBounds.bottom)
    assertTrue(searchAtRest.top > signedInBounds.bottom)
    assertDpNear(10.dp, controlAtRest.top - searchAtRest.bottom, "search-to-control gap at rest")
    assertDpNear(12.dp, gridAtRest.top - controlAtRest.bottom, "control-to-grid gap at rest")
    assertSingleHeading()
    onNodeWithContentDescription(getString(Res.string.janitor_more)).assertIsDisplayed()
  }

  private suspend fun ComposeUiTest.assertScrolledPhoneBounds(
    titleText: String,
    signedInText: String,
    restingHeaderHeight: Dp,
  ) {
    val barScrolled = onNodeWithTag(JANITOR_TOP_BAR_TAG).getBoundsInRoot()
    val headerScrolled = onNodeWithTag(JANITOR_PINNED_HEADER_TAG).getBoundsInRoot()
    val barTitleBounds = onNodeWithText(titleText).getBoundsInRoot()
    val backScrolled = onNodeWithTag(JANITOR_COLLAPSED_BACK_TAG).getBoundsInRoot()
    val searchScrolled = onNode(hasSetTextAction()).getBoundsInRoot()
    val controlScrolled = onNodeWithTag(JANITOR_LIST_CONTROL_TAG).getBoundsInRoot()
    val gridScrolled = onNode(hasScrollToIndexAction()).getBoundsInRoot()

    assertEquals(0.dp, barScrolled.top)
    assertDpNear(48.dp, barScrolled.height, "bar height scrolled")
    assertDpNear(44.dp, backScrolled.width, "collapsed back button width")
    assertDpNear(48.dp, backScrolled.height, "collapsed back button height")
    assertTrue(headerScrolled.height < restingHeaderHeight)
    assertDpNear(4.dp, searchScrolled.top - barScrolled.bottom, "bar-to-search gap scrolled")
    assertDpNear(10.dp, controlScrolled.top - searchScrolled.bottom, "search-to-control gap scrolled")
    assertDpNear(12.dp, gridScrolled.top - controlScrolled.bottom, "control-to-grid gap scrolled")
    val expectedPinnedTop = 48.dp + 4.dp + searchScrolled.height + 10.dp + controlScrolled.height + 12.dp
    assertDpNear(expectedPinnedTop, headerScrolled.height, "pinned top height")
    assertTrue(
      headerScrolled.height in 150.dp..178.dp,
      "expected ~156 dp pinned top (within compact touch-target budget), got ${headerScrolled.height}",
    )
    assertTrue(barTitleBounds.top >= barScrolled.top && barTitleBounds.bottom <= barScrolled.bottom)
    assertSingleHeading()
    assertTrue(onAllNodesWithText(signedInText).fetchSemanticsNodes().isEmpty())
    onNodeWithContentDescription(getString(Res.string.janitor_more)).assertIsDisplayed()
  }

  @Test
  fun scrolledDownAnyListOrFollowingPinnedControlsWork() = runComposeUiTest {
    LocalHttpStubServer(::manyItemsResponse).use { server ->
      LiveLibrary.use(extraModule = janitorTestModule(server.baseUrl)) { library ->
        val navigator = showJanitorLibrary(library, width = 400.dp, height = 760.dp)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForJanitorText("Trending24h 1")

        val signedInText = getString(Res.string.janitor_signed_in)
        val lists = JanitorList.entries
        for (i in lists.indices) {
          val current = lists[i]
          waitForJanitorText("${current.name} 1")
          swipeGridUp()

          val headerBounds = onNodeWithTag(JANITOR_PINNED_HEADER_TAG).getBoundsInRoot()
          assertEquals(0.dp, headerBounds.top)
          assertTrue(onAllNodesWithText(signedInText).fetchSemanticsNodes().isEmpty())
          onNodeWithContentDescription(getString(Res.string.all_characters)).assertIsDisplayed()
          onNode(hasSetTextAction()).assertIsDisplayed()

          if (i + 1 < lists.size) {
            val next = lists[i + 1]
            onNodeWithText(getString(next.labelRes)).performScrollTo().performClick()
            waitForJanitorText("${next.name} 1")
            onNodeWithText(signedInText).assertIsDisplayed()
          }
        }

        onNodeWithContentDescription(getString(Res.string.all_characters)).performClick()
        waitUntil(timeoutMillis = JANITOR_TEST_WAIT_MILLIS) {
          navigator.stack(Destination.Library).lastOrNull() != JanitorBrowseRoute
        }
      }
    }
  }

  @Test
  fun shortWindowCollapsesSearchAndBarSearchIconExpandsAndFocuses() = runComposeUiTest {
    LocalHttpStubServer(::manyItemsResponse).use { server ->
      LiveLibrary.use(extraModule = janitorTestModule(server.baseUrl)) { library ->
        val navigator = showJanitorLibrary(library, width = 800.dp, height = 400.dp)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForJanitorText("Trending24h 1")

        val searchDesc = getString(Res.string.janitor_search_action)
        onNode(hasSetTextAction()).assertIsDisplayed()
        assertTrue(onAllNodesWithContentDescription(searchDesc).fetchSemanticsNodes().isEmpty())

        val headerAtRest = onNodeWithTag(JANITOR_PINNED_HEADER_TAG).getBoundsInRoot()
        swipeGridUp()

        val headerScrolled = onNodeWithTag(JANITOR_PINNED_HEADER_TAG).getBoundsInRoot()
        assertTrue(headerScrolled.height < headerAtRest.height)
        assertTrue(headerScrolled.height <= 130.dp, "expected short-window pinned header, got ${headerScrolled.height}")
        assertTrue(onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty())
        onNodeWithContentDescription(searchDesc).assertIsDisplayed().performClick()
        waitForIdle()

        onNode(hasSetTextAction()).assertIsDisplayed().assertIsFocused()
        onNodeWithText(getString(Res.string.janitor_signed_in)).assertIsDisplayed()
      }
    }
  }

  @Test
  fun returningFromPushedPageKeepsCollapsedHeader() = runComposeUiTest {
    LocalHttpStubServer(::manyItemsResponse).use { server ->
      LiveLibrary.use(extraModule = janitorTestModule(server.baseUrl)) { library ->
        val navigator = showJanitorLibrary(library, width = 400.dp, height = 760.dp)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForJanitorText("Trending24h 1")

        val signedInText = getString(Res.string.janitor_signed_in)
        swipeGridUp()
        assertTrue(onAllNodesWithText(signedInText).fetchSemanticsNodes().isEmpty())

        runOnIdle { navigator.openJanitorSignIn() }
        waitForIdle()
        runOnIdle { navigator.closeWithoutAsking(Destination.Library, JanitorSignInRoute) }
        waitForIdle()

        val barBounds = onNodeWithTag(JANITOR_TOP_BAR_TAG).getBoundsInRoot()
        val titleBounds = onNodeWithText(getString(Res.string.janitor_title)).getBoundsInRoot()
        assertTrue(titleBounds.top >= barBounds.top && titleBounds.bottom <= barBounds.bottom)
        assertTrue(onAllNodesWithText(signedInText).fetchSemanticsNodes().isEmpty())
      }
    }
  }

  @Test
  fun authChangeAloneKeepsScrollAndCollapsedHeader() = runComposeUiTest {
    val items = (1..16).map { idx ->
      JanitorResult(
        id = "c-$idx",
        name = "Card $idx",
        creatorName = "Maker",
        creatorId = "u1",
        description = "Card $idx description.",
        avatarUrl = null,
        tags = listOf("Fantasy"),
        isNsfw = false,
        totalTokens = 100,
        chatCount = 1,
        messageCount = 1,
      )
    }
    var auth by mutableStateOf(JanitorAuthStatus.SignedIn)
    setContent {
      GlorianaTheme(widthClass = WidthClass.Compact) {
        CompositionLocalProvider(
          LocalShellNavigator provides rememberShellNavigator(Destination.Library),
          LocalSafeArea provides WindowInsets(0),
        ) {
          val searchFocus = remember { FocusRequester() }
          Box(Modifier.size(400.dp, 760.dp)) {
            JanitorBrowseContent(
              state = JanitorBrowseState(
                auth = auth,
                selectedList = JanitorList.Trending24h,
                feed = JanitorFeedState.Loaded(
                  items = items,
                  page = 1,
                  hasMore = false,
                  reachedPaginationLimit = false,
                ),
              ),
              browseNotice = null,
              searchFocus = searchFocus,
              fetchAvatar = { null },
              onBack = {},
              onSignIn = {},
              onIntent = {},
            )
          }
        }
      }
    }
    waitForIdle()

    swipeGridUp()
    assertTrue(onAllNodesWithText(getString(Res.string.janitor_signed_in)).fetchSemanticsNodes().isEmpty())

    runOnIdle { auth = JanitorAuthStatus.SessionEnded }
    waitForIdle()

    val barBounds = onNodeWithTag(JANITOR_TOP_BAR_TAG).getBoundsInRoot()
    val titleBounds = onNodeWithText(getString(Res.string.janitor_title)).getBoundsInRoot()
    assertTrue(titleBounds.top >= barBounds.top && titleBounds.bottom <= barBounds.bottom)
    assertTrue(onAllNodesWithText(getString(Res.string.janitor_signed_out)).fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun workbenchSlashExpandsCollapsedHeaderAndFocusesSearch() = runComposeUiTest {
    LocalHttpStubServer(::manyItemsResponse).use { server ->
      LiveLibrary.use(extraModule = janitorTestModule(server.baseUrl)) { library ->
        val navigator = showJanitorLibrary(library, width = 1100.dp, height = 400.dp)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForJanitorText("Trending24h 1")

        swipeGridUp()
        assertTrue(onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty())

        val tab = onNodeWithText(getString(Res.string.janitor_list_trending_24h))
        tab.requestFocus()
        tab.performKeyInput { pressKey(Key.Slash) }
        waitForIdle()

        onNode(hasSetTextAction()).assertIsDisplayed().assertIsFocused()
      }
    }
  }

  @Test
  fun detailPaneListStripRunsToPaneEdgesWithColumnPlusGutterPadding() =
    runSkikoComposeUiTest(Size(1400f, 800f), Density(1f)) {
      LocalHttpStubServer(::manyItemsResponse).use { server ->
        LiveLibrary.use(extraModule = janitorTestModule(server.baseUrl)) { library ->
          val navigator = showJanitorLibrary(library, width = 1400.dp, height = 800.dp)
          runOnIdle { navigator.openJanitorBrowse() }
          waitForJanitorText("Trending24h 1")
          waitForIdle()

          val pane = onNodeWithTag(WORKBENCH_DETAIL_PANE_TAG).getBoundsInRoot()
          val paneWidth = pane.right - pane.left
          assertTrue(paneWidth > DetailMaxWidth, "Detail pane should exceed 700 dp column, got $paneWidth")
          val expectedInset = (paneWidth - DetailMaxWidth) / 2 + 20.dp

          val trending = getString(Res.string.janitor_list_trending_24h)
          val viewport = onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and
              hasAnyDescendant(hasText(trending)),
          ).getBoundsInRoot()
          val track = onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
              hasAnyDescendant(hasText(trending)),
          ).getBoundsInRoot()
          val searchField = onNode(hasSetTextAction()).getBoundsInRoot()

          assertDpNear(pane.left, viewport.left, "detail pane viewport start")
          assertDpNear(pane.right, viewport.right, "detail pane viewport end")
          assertDpNear(expectedInset, track.left - pane.left, "detail pane start content padding")
          assertDpNear(searchField.left, track.left, "track aligns with search field")
        }
      }
    }

  @Test
  fun detailPaneOverflowingStripEndsAtColumnPlusGutterPadding() = runComposeUiTest {
    var selected by mutableStateOf(JanitorList.Trending24h)
    setContent {
      val base = LocalDensity.current
      CompositionLocalProvider(
        LocalDensity provides Density(base.density, fontScale = 2f),
        LocalDetailColumnInset provides (1000.dp - DetailMaxWidth) / 2,
        LocalShellNavigator provides rememberShellNavigator(Destination.Library),
        LocalSafeArea provides WindowInsets(0),
      ) {
        GlorianaTheme(widthClass = WidthClass.Expanded) {
          val searchFocus = remember { FocusRequester() }
          Box(Modifier.size(1000.dp, 800.dp)) {
            JanitorBrowseContent(
              state = JanitorBrowseState(
                auth = JanitorAuthStatus.SignedIn,
                selectedList = selected,
                feed = JanitorFeedState.Loaded(emptyList(), page = 1, hasMore = false, reachedPaginationLimit = false),
              ),
              browseNotice = null,
              searchFocus = searchFocus,
              fetchAvatar = { null },
              onBack = {},
              onSignIn = {},
              onIntent = { intent ->
                if (intent is JanitorBrowseIntent.SelectList) selected = intent.list
              },
            )
          }
        }
      }
    }
    waitForIdle()

    val expectedInset = (1000.dp - DetailMaxWidth) / 2 + 20.dp
    val trending = getString(Res.string.janitor_list_trending_24h)
    val viewport = onNode(
      SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and
        hasAnyDescendant(hasText(trending)),
    ).getBoundsInRoot()
    val startTrack = onNode(
      SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
        hasAnyDescendant(hasText(trending)),
    ).getBoundsInRoot()

    assertDpNear(0.dp, viewport.left, "pane left")
    assertDpNear(1000.dp, viewport.right, "pane right")
    assertDpNear(expectedInset, startTrack.left, "start content padding")
    assertDpNear(1000.dp, startTrack.right, "overflows to pane right edge")

    runOnIdle { selected = JanitorList.Following }
    waitForIdle()

    val endTrack = onNode(
      SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
        hasAnyDescendant(hasText(trending)),
    ).getBoundsInRoot()
    assertDpNear(expectedInset, 1000.dp - endTrack.right, "end content padding")
    assertTrue(endTrack.left < startTrack.left, "strip scrolled left to reveal end padding")
  }

  @Test
  fun mediumWidthBrowseNoticeIsNotCappedAtDetailMaxWidth() = runComposeUiTest {
    setContent {
      GlorianaTheme(widthClass = WidthClass.Medium) {
        CompositionLocalProvider(
          LocalShellNavigator provides rememberShellNavigator(Destination.Library),
          LocalSafeArea provides WindowInsets(0),
        ) {
          val searchFocus = remember { FocusRequester() }
          Box(Modifier.size(750.dp, 600.dp)) {
            JanitorBrowseContent(
              state = JanitorBrowseState(
                auth = JanitorAuthStatus.SignedIn,
                selectedList = JanitorList.Trending24h,
                feed = JanitorFeedState.Loaded(
                  items = emptyList(),
                  page = 1,
                  hasMore = false,
                  reachedPaginationLimit = false,
                ),
              ),
              browseNotice = JanitorNotice(Uuid.random(), AppMessage("Imported to your Library")),
              searchFocus = searchFocus,
              fetchAvatar = { null },
              onBack = {},
              onSignIn = {},
              onIntent = {},
            )
          }
        }
      }
    }
    waitUntil(timeoutMillis = JANITOR_TEST_WAIT_MILLIS) {
      onAllNodesWithText("Imported to your Library").fetchSemanticsNodes().isNotEmpty()
    }
    val titleLeft = onNodeWithText(getString(Res.string.janitor_title)).getBoundsInRoot().left
    val snackbar = onNodeWithText("Imported to your Library").getBoundsInRoot()
    assertDpNear(16.dp, titleLeft, "medium title on gutter")
    assertTrue(
      snackbar.left < 40.dp,
      "medium notice should start near the gutter, not centred in a 700 dp column (got ${snackbar.left})",
    )
  }

  private fun ComposeUiTest.assertSingleHeading() {
    val headings = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes()
    assertEquals(1, headings.size)
  }

  private fun assertDpNear(expected: Dp, actual: Dp, label: String, tolerance: Dp = 1.dp) {
    assertTrue(
      abs((actual - expected).value) <= tolerance.value,
      "expected $label near $expected (±$tolerance), got $actual",
    )
  }

  private fun ComposeUiTest.swipeGridUp() {
    repeat(3) {
      onNode(hasScrollToIndexAction()).performTouchInput {
        swipeUp(startY = bottom - 4f, endY = top + 4f)
      }
      waitForIdle()
    }
  }
}

private fun manyItemsResponse(req: RecordedHttpRequest): StubHttpResponse {
  if (req.path != "/hampter/characters") {
    return StubHttpResponse.json("""{"message":"not found"}""", status = 404)
  }
  val list = janitorRequestList(req)
  val items = (1..16).map { idx ->
    janitorCardJson("${list.name}-$idx", "${list.name} $idx", "Maker", "Card $idx description.", listOf("Fantasy"))
  }
  return StubHttpResponse.json(janitorPageJson(1, 16, 16, items))
}
