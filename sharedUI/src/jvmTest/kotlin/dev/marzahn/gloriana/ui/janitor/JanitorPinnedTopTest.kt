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
import androidx.compose.ui.test.onRoot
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
import androidx.compose.ui.unit.DpRect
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
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.assertSideBySide
import dev.marzahn.gloriana.ui.testing.assertStacked
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class JanitorPinnedTopTest {
  @Test
  fun phoneWidthAtRestAndScrolledStacksItsPinnedPartsUnderOneHeading() = runComposeUiTest {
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
    barAtRest: DpRect,
  ) {
    assertFillsTheScreenTopAtTouchHeight(barAtRest)
    assertStacked(
      "the bar" to barAtRest,
      "the title" to onNodeWithText(titleText).getBoundsInRoot(),
      "the sign-in state" to onNodeWithText(signedInText).getBoundsInRoot(),
      *searchControlAndGrid(),
    )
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

    assertFillsTheScreenTopAtTouchHeight(barScrolled)
    assertTrue(headerScrolled.height < restingHeaderHeight)
    assertTrue(backScrolled.height >= PlatformMinimumTouchTarget, "back button $backScrolled is too small to touch")
    assertSideBySide("the back button" to backScrolled, "the title" to barTitleBounds)
    assertStacked("the bar" to barScrolled, *searchControlAndGrid())
    assertTrue(barTitleBounds.top >= barScrolled.top && barTitleBounds.bottom <= barScrolled.bottom)
    assertSingleHeading()
    assertTrue(onAllNodesWithText(signedInText).fetchSemanticsNodes().isEmpty())
    onNodeWithContentDescription(getString(Res.string.janitor_more)).assertIsDisplayed()
  }

  private fun ComposeUiTest.assertFillsTheScreenTopAtTouchHeight(bar: DpRect) {
    assertEquals(onRoot().getBoundsInRoot().top, bar.top)
    assertTrue(bar.height >= PlatformMinimumTouchTarget, "the bar $bar is too small to touch")
  }

  private fun ComposeUiTest.searchControlAndGrid() = arrayOf(
    "the search field" to onNode(hasSetTextAction()).getBoundsInRoot(),
    "the list control" to onNodeWithTag(JANITOR_LIST_CONTROL_TAG).getBoundsInRoot(),
    "the grid" to onNode(hasScrollToIndexAction()).getBoundsInRoot(),
  )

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
          assertEquals(onRoot().getBoundsInRoot().top, headerBounds.top)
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
        val grid = onNode(hasScrollToIndexAction()).getBoundsInRoot()
        assertTrue(grid.height > headerScrolled.height, "the header $headerScrolled leaves too little for $grid")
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
          val columnLeft = pane.left + (paneWidth - DetailMaxWidth) / 2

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

          assertOn(pane.left, viewport.left, "detail pane viewport start")
          assertOn(pane.right, viewport.right, "detail pane viewport end")
          assertTrue(track.left > columnLeft, "the lists $track start outside the column at $columnLeft")
          assertOn(searchField.left, track.left, "track aligned with the search field")
        }
      }
    }

  @Test
  fun detailPaneOverflowingStripEndsWithThePaddingItStartsWith() = runComposeUiTest {
    val paneWidth = 1000.dp
    val columnInset = (paneWidth - DetailMaxWidth) / 2
    var selected by mutableStateOf(JanitorList.Trending24h)
    setContent {
      val base = LocalDensity.current
      CompositionLocalProvider(
        LocalDensity provides Density(base.density, fontScale = 2f),
        LocalDetailColumnInset provides columnInset,
        LocalShellNavigator provides rememberShellNavigator(Destination.Library),
        LocalSafeArea provides WindowInsets(0),
      ) {
        GlorianaTheme(widthClass = WidthClass.Expanded) {
          val searchFocus = remember { FocusRequester() }
          Box(Modifier.size(paneWidth, 800.dp)) {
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

    val trending = getString(Res.string.janitor_list_trending_24h)
    val viewport = onNode(
      SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and
        hasAnyDescendant(hasText(trending)),
    ).getBoundsInRoot()
    val startTrack = onNode(
      SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
        hasAnyDescendant(hasText(trending)),
    ).getBoundsInRoot()

    assertOn(paneWidth, viewport.width, "strip width")
    assertTrue(startTrack.left > columnInset, "the lists $startTrack start outside the column at $columnInset")
    assertOn(paneWidth, startTrack.right, "overflowing end at the pane's edge")

    runOnIdle { selected = JanitorList.Following }
    waitForIdle()

    val endTrack = onNode(
      SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
        hasAnyDescendant(hasText(trending)),
    ).getBoundsInRoot()
    assertOn(startTrack.left - viewport.left, viewport.right - endTrack.right, "end content padding")
    assertTrue(endTrack.left < startTrack.left, "strip scrolled left to reveal end padding")
  }

  @Test
  fun mediumWidthBrowseNoticeIsNotCappedAtDetailMaxWidth() = runComposeUiTest {
    val mediumWidth = 750.dp
    setContent {
      GlorianaTheme(widthClass = WidthClass.Medium) {
        CompositionLocalProvider(
          LocalShellNavigator provides rememberShellNavigator(Destination.Library),
          LocalSafeArea provides WindowInsets(0),
        ) {
          val searchFocus = remember { FocusRequester() }
          Box(Modifier.size(mediumWidth, 600.dp)) {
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
    val centredColumnLeft = (mediumWidth - DetailMaxWidth) / 2
    assertTrue(titleLeft < centredColumnLeft, "the title starts at $titleLeft, in a centred column")
    assertTrue(snackbar.left < centredColumnLeft + titleLeft, "the notice starts at $snackbar, in a centred column")
  }

  private fun ComposeUiTest.assertSingleHeading() {
    val headings = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes()
    assertEquals(1, headings.size)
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
