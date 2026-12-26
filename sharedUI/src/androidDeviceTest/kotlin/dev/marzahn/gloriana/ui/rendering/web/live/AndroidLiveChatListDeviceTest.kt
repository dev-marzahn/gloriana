package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.rendering.web.LiveWebViewEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val CHAT_LIST_WIDTH = 400.dp
private val CHAT_LIST_HEIGHT = 600.dp
private val OLDER_MESSAGES_HEIGHT = CHAT_LIST_HEIGHT * 2
private const val SCROLL_TO_OLDEST_PX = 100_000f
private const val OLDER_MESSAGES_SCROLL_PX = 400

class AndroidLiveChatListDeviceTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var env: LiveWebViewEnvironment
  private lateinit var message: LiveWebMessageDriver

  @Before
  fun setUp() = runBlocking {
    env = LiveWebViewEnvironment.create()
    message = LiveWebMessageDriver(compose, env)
  }

  @After
  fun tearDown() = runBlocking { env.close() }

  @Test
  fun aChatListUnderLookaheadMakesRoomForAnOpenedSectionAndTakesItBackWhenItCloses() {
    val coordinator = LiveWebCoordinator()
    val list = LazyListState()
    val snapshotHeight = message.goLive(STYLED_SECTION, JavaScriptPolicy(), coordinator) { content ->
      LookaheadChatList(list, content)
    }

    val initialItemHeight = compose.runOnIdle { list.onlyItemHeight() }
    message.tapLiveSummary()
    message.awaitHeight { it > snapshotHeight * OPEN_SECTION_GROWTH }
    compose.runOnIdle {
      assertTrue(list.onlyItemHeight() > initialItemHeight * OPEN_SECTION_GROWTH)
      assertTrue(list.canScrollForward)
      list.dispatchRawDelta(SCROLL_TO_OLDEST_PX)
    }
    message.tapLiveSummary()
    message.awaitHeight { abs(it - snapshotHeight) <= HEIGHT_TOLERANCE_PX }
    compose.runOnIdle {
      assertTrue(abs(list.onlyItemHeight() - initialItemHeight) <= HEIGHT_TOLERANCE_PX)
      assertFalse(list.canScrollForward)
      assertTrue(coordinator.activeToken.value != null)
    }
  }

  @Test
  fun aLiveMessageScrolledOutOfTheChatListTurnsBackIntoASnapshot() {
    val coordinator = LiveWebCoordinator()
    val list = LazyListState()
    val marked = STYLED_SECTION + "<div style='height:16px;background:lime'></div>"
    val baseline = message.goLive(marked, JavaScriptPolicy(), coordinator) { content ->
      LookaheadChatList(list, content, olderMessagesHeight = OLDER_MESSAGES_HEIGHT)
    }

    message.tapLiveSummary()
    message.awaitView { it?.focused == true }
    message.awaitHeight { it > baseline * OPEN_SECTION_GROWTH }
    list.scrollTo(index = 1, scrollOffset = OLDER_MESSAGES_SCROLL_PX)
    compose.waitForIdle()
    assertTrue(coordinator.activeToken.value == null)

    list.scrollTo(index = 0)
    message.awaitExpandedSnapshot(baseline)
    val summaryOffset = compose.runOnIdle {
      val item = list.layoutInfo.visibleItemsInfo.first { it.index == 0 }
      item.size - list.layoutInfo.viewportSize.height
    }
    list.scrollTo(index = 0, scrollOffset = summaryOffset)
    compose.runOnIdle { assertTrue(list.firstVisibleItemScrollOffset == summaryOffset) }
    message.tapSnapshotSection("Status")
    list.scrollTo(index = 0)
    message.awaitHeight { it == baseline }
    message.assertReturnedSnapshot(baseline)
  }

  @Test
  fun aFocusedLivePageLeavesTheChatListCleanlyWhenItStopsBeingLive() {
    val coordinator = LiveWebCoordinator()
    val list = LazyListState()
    message.goLive(STYLED_SECTION, JavaScriptPolicy(), coordinator) { content ->
      LookaheadChatList(list, content, olderMessagesHeight = OLDER_MESSAGES_HEIGHT)
    }

    message.tapLiveSummary()
    message.awaitView { it?.focused == true }
    coordinator.clear()
    message.awaitView { it == null }
    message.assertMessageShown()
  }
}

private fun LazyListState.onlyItemHeight(): Int = layoutInfo.visibleItemsInfo.single().size

private fun LazyListState.scrollTo(index: Int, scrollOffset: Int = 0) {
  runBlocking(Dispatchers.Main) { withTimeout(WAIT_MS) { scrollToItem(index, scrollOffset) } }
}

@Composable
private fun LookaheadChatList(
  list: LazyListState,
  message: @Composable () -> Unit,
  olderMessagesHeight: Dp = 0.dp,
) {
  LookaheadScope {
    LazyColumn(
      Modifier.size(CHAT_LIST_WIDTH, CHAT_LIST_HEIGHT),
      state = list,
      reverseLayout = true,
      verticalArrangement = Arrangement.Top,
    ) {
      item { message() }
      if (olderMessagesHeight > 0.dp) item { Spacer(Modifier.height(olderMessagesHeight)) }
    }
  }
}
