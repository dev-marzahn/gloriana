package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.fleeksoft.ksoup.Ksoup
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.pipeline.sha256Hex
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.live.UnsupportedLiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotTargets
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SummaryRow
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshot
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_TIMEOUT_MS = 5_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ShownBlockStatesTest {
  private val chat = Uuid.random()
  private val status = BlockKind.Html("Status")

  private fun stored(open: Boolean, revision: Long) = ChatDisplayState(
    blockStates = mapOf(status to open),
    blockRevisions = mapOf(status to revision),
  )

  @Test
  fun `a toggle shows in the next frame before the saved states come back`() = runComposeUiTest {
    val saves = mutableListOf<ChatIntent.SetBlockOpen>()
    lateinit var shown: BlockStates
    setContent { shown = rememberShownBlockStates(chat, stored(true, 1)) { saves += it }.visible }
    waitForIdle()
    mainClock.autoAdvance = false
    runOnIdle { shown.toggle(status, defaultOpen = true) }
    mainClock.advanceTimeByFrame()
    assertFalse(shown.isOpen(status, defaultOpen = true))
    assertEquals(status, saves.single().kind)
    assertFalse(saves.single().open)
  }

  @Test
  fun `a reversal survives older emissions even when both saves finished before either read`() = runComposeUiTest {
    var saved by mutableStateOf(stored(true, 1))
    val saves = mutableListOf<ChatIntent.SetBlockOpen>()
    lateinit var shown: BlockStates
    setContent { shown = rememberShownBlockStates(chat, saved) { saves += it }.visible }
    runOnIdle { shown.toggle(status, defaultOpen = true) }
    runOnIdle { shown.toggle(status, defaultOpen = true) }
    runOnIdle {
      saves.first().onSaved(2)
      saves.last().onSaved(3)
    }
    runOnIdle { saved = stored(false, 2) }
    runOnIdle { assertTrue(shown.isOpen(status, defaultOpen = true)) }
    runOnIdle { saved = stored(true, 3) }
    runOnIdle { assertTrue(shown.isOpen(status, defaultOpen = true)) }
    runOnIdle { saved = stored(false, 4) }
    runOnIdle { assertFalse(shown.isOpen(status, defaultOpen = true)) }
  }

  @Test
  fun `a rejected reversal restores the last successful write even before its read arrives`() = runComposeUiTest {
    val saves = mutableListOf<ChatIntent.SetBlockOpen>()
    lateinit var shown: BlockStates
    setContent { shown = rememberShownBlockStates(chat, stored(true, 1)) { saves += it }.visible }
    runOnIdle { shown.toggle(status, defaultOpen = true) }
    runOnIdle { shown.toggle(status, defaultOpen = true) }
    runOnIdle { saves.first().onSaved(2) }
    runOnIdle { saves.last().onSaved(null) }
    runOnIdle { assertFalse(shown.isOpen(status, defaultOpen = true)) }
  }

  @Test
  fun `a rejected write rolls back and unrelated rows still move into place`() = runComposeUiTest {
    fun reply(text: String) = shownMessage(Uuid.random(), false, text, MessageLook.Complete)
    val older = reply("Harbour")
    val newer = reply("Lighthouse")
    val section = reply("<details><summary>Status</summary>Ready</details>")
    var page by mutableStateOf(testChatPage(listOf(older, newer, section)))
    lateinit var save: ChatIntent.SetBlockOpen
    val actions = testChatPageActions.copy(on = { save = it as ChatIntent.SetBlockOpen })
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        val rendering = remember { MessageRendering() }
        ChatMessages(page, MessageWorkUi.Idle, actions, rememberLazyListState(), rendering = rendering)
      }
    }
    onNodeWithText("Status").performClick()
    onNodeWithText("Ready").assertExists()
    runOnIdle { save.onSaved(null) }
    onNodeWithText("Ready").assertDoesNotExist()
    fun top() = onNode(hasContentDescription("Harbour", substring = true), useUnmergedTree = true)
      .fetchSemanticsNode().boundsInRoot.top
    val before = top()
    mainClock.autoAdvance = false
    runOnIdle { page = page.copy(messages = listOf(newer, older, section)) }
    val positions = List(30) {
      mainClock.advanceTimeByFrame()
      top()
    }
    assertTrue(positions.any { it > before && it < positions.last() }, "$before -> $positions")
  }

  @Test
  fun `under reduced motion a native block publishes on the same frame as a web snapshot sharing its summary`() =
    runComposeUiTest {
      val webOpenRequested = CompletableDeferred<Unit>()
      val releaseWebOpen = CompletableDeferred<Unit>()
      val renderer = object : SnapshotRenderer {
        override suspend fun render(request: SnapshotRequest): SnapshotResult {
          val isOpen = Ksoup.parse(request.page.html).select("details[open]").isNotEmpty()
          if (isOpen) {
            webOpenRequested.complete(Unit)
            releaseWebOpen.await()
          }
          val w = request.environment.widthPx
          val summary = SummaryRow(sha256Hex("Status"), isOpen, Rect(0f, 0f, w.toFloat(), 48f), row = 0)
          return SnapshotResult.Ready(testSnapshot(w, 120, SnapshotTargets(summaries = listOf(summary))))
        }
      }
      val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
      stopKoin()
      startKoin {
        modules(
          module {
            single<SnapshotRenderer> { renderer }
            single { cache }
            single<LiveWebViewHost> { UnsupportedLiveWebViewHost }
          },
        )
      }
      try {
        fun reply(text: String) = shownMessage(Uuid.random(), false, text, MessageLook.Complete)
        val webHtml = "<style>.w{display:grid;}</style><div class=\"w\">" +
          "<details><summary>Status</summary>WebBody</details></div>"
        val webMessage = reply(webHtml)
        val nativeMessage = reply("<details><summary>Status</summary>NativeBody</details>")
        val page = testChatPage(listOf(webMessage, nativeMessage))
        val actions = testChatPageActions.copy(on = { (it as ChatIntent.SetBlockOpen).onSaved(1L) })

        setContent {
          CompositionLocalProvider(LocalDensity provides Density(1f)) {
            GlorianaTheme(WidthClass.of(400.dp), reducedMotion = true) {
              val rendering = remember { MessageRendering() }
              ChatMessages(page, MessageWorkUi.Idle, actions, rememberLazyListState(), rendering = rendering)
            }
          }
        }
        val collapsed = runBlocking { getString(Res.string.details_collapsed) }
        val expanded = runBlocking { getString(Res.string.details_expanded) }
        fun webPictureShows(state: String) =
          onAllNodes(hasContentDescription("Status") and hasStateDescription(state)).fetchSemanticsNodes().isNotEmpty()
        fun nativeIsOpen() = onAllNodes(hasText("NativeBody")).fetchSemanticsNodes().isNotEmpty()
        waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { webPictureShows(collapsed) }
        mainClock.autoAdvance = false
        assertFalse(nativeIsOpen())

        onNodeWithText("Status").performClick()
        repeat(10) {
          mainClock.advanceTimeByFrame()
          assertFalse(nativeIsOpen())
        }
        waitUntil(timeoutMillis = WAIT_TIMEOUT_MS) { webOpenRequested.isCompleted }
        assertFalse(nativeIsOpen())

        releaseWebOpen.complete(Unit)
        repeat(10) {
          mainClock.advanceTimeByFrame()
          assertEquals(webPictureShows(expanded), nativeIsOpen())
        }
        assertTrue(nativeIsOpen())
      } finally {
        stopKoin()
      }
    }

  @Test
  fun `under coordinated reveal staged state and generation advance together after SideEffect`() = runComposeUiTest {
    val reveal = SectionReveal()
    val observed = mutableListOf<Triple<Boolean, Boolean, SectionReveal.Generation?>>()
    lateinit var current: ShownBlockStates
    setContent {
      current = rememberShownBlockStates(chat, stored(false, 1), reveal) { it.onSaved(2) }
      observed += Triple(
        current.visible.isOpen(status, defaultOpen = false),
        current.staged.isOpen(status, defaultOpen = false),
        current.generation,
      )
    }
    waitForIdle()
    observed.clear()

    mainClock.autoAdvance = false
    runOnIdle { current.visible.toggle(status, defaultOpen = false) }
    advanceFramesUntil { current.generation != null }

    assertTrue(observed.none { (_, stagedOpen, gen) -> stagedOpen && gen == null }, "$observed")
    val generation = assertNotNull(current.generation)
    assertTrue(current.staged.isOpen(status, defaultOpen = false))
    assertFalse(current.visible.isOpen(status, defaultOpen = false))

    reveal.seal(generation)
    advanceFramesUntil { current.visible.isOpen(status, defaultOpen = false) }
  }

  private fun ComposeUiTest.advanceFramesUntil(maxFrames: Int = 20, condition: () -> Boolean) {
    repeat(maxFrames) {
      if (condition()) return
      mainClock.advanceTimeByFrame()
    }
    assertTrue(condition())
  }
}
