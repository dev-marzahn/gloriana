package dev.marzahn.gloriana.ui.rendering.blocks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.fleeksoft.ksoup.Ksoup
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.rendering.storage.BlockStateRepository
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.startedChat
import dev.marzahn.gloriana.ui.rendering.native.NativeBlock
import dev.marzahn.gloriana.ui.rendering.native.walkNativeTree
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.sha256Hex
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.live.LiveSections
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebRequest
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebState
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.live.SectionInput
import dev.marzahn.gloriana.ui.rendering.web.live.SectionToggles
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.TestTier2SnapshotMessage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.WebTierDisplay
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class WebDetailsStateTest {
  private val webDetailsMarkup =
    "<style>.box{display:grid;}</style>" +
      "<div class=\"box\">" +
      "<details><summary>Spoiler</summary><p>Secret</p></details>" +
      "<details open><summary>Ledger</summary><p>Entry</p></details>" +
      "</div>"

  @Test
  fun `web sections follow remembered summaries without mutating the source tree`() {
    val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(webDetailsMarkup))
    val sourceTree = parsed.tree

    val defaults = LiveSections(indexWebDetails(sourceTree, "Details"), BlockStates(emptyMap()) { _, _ -> })
    assertEquals(listOf(false, true), defaults.tree.freshBody().select("details").map { it.hasAttr("open") })

    val states = BlockStates(
      mapOf(
        BlockKind.Html("Spoiler") to true,
        BlockKind.Html("Ledger") to false,
      ),
    ) { _, _ -> }
    val updated = LiveSections(indexWebDetails(sourceTree, "Details"), states).tree

    val sourceDetails = sourceTree.freshBody().select("details")
    assertFalse(sourceDetails[0].hasAttr("open"))
    assertTrue(sourceDetails[1].hasAttr("open"))

    val page = WebDocument.build(updated)
    val built = Ksoup.parse(page.html).body().select("details")
    assertEquals(2, built.size)
    assertTrue(built[0].hasAttr("open"))
    assertFalse(built[1].hasAttr("open"))
  }

  @Test
  fun `named sections can both stay open on redraw and in the next reply`() {
    val states = BlockStates(mapOf(BlockKind.Html("Status") to true, BlockKind.Html("Notebook") to true)) { _, _ -> }
    fun section(label: String) = "<details name='group'><summary>$label</summary></details>"
    val status = section("Status")
    val notebook = section("Notebook")
    for (reply in listOf(status + notebook, notebook + status)) {
      val source = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(reply)).tree
      val document = WebDocument.build(LiveSections(indexWebDetails(source, "Details"), states).tree)
      assertEquals(2, Ksoup.parse(document.html).select("details[open]:not([name])").size)
    }
  }

  @Test
  fun `native and web tiers derive the same summary key for rich summary markup`() {
    val markup = "<details><summary>  <b>Field</b><br>  <code>notes</code> </summary><p>One</p></details>" +
      "<details><p>Two</p></details>"
    val parsed = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(markup))
    val nativeBlocks = walkNativeTree(parsed.tree).filterIsInstance<NativeBlock.Details>()
    val webElements = parsed.tree.freshBody().select("details")

    assertEquals(2, nativeBlocks.size)
    assertEquals(2, webElements.size)
    val firstNativeKey = detailsSummaryKey(nativeBlocks[0].summary)
    val firstWebKey = detailsSummaryKey(webElements[0])
    val secondNativeKey = detailsSummaryKey(nativeBlocks[1].summary)
    val secondWebKey = detailsSummaryKey(webElements[1])
    assertEquals("Field notes", firstNativeKey)
    assertEquals(firstNativeKey, firstWebKey)
    assertEquals("", secondNativeKey)
    assertEquals(secondNativeKey, secondWebKey)

    val states = BlockStates(
      mapOf(
        BlockKind.Html(firstNativeKey) to true,
        BlockKind.Html(secondNativeKey) to true,
      ),
    ) { _, _ -> }
    val updated = LiveSections(indexWebDetails(parsed.tree, "Details"), states).tree.freshBody().select("details")
    assertTrue(updated[0].hasAttr("open"))
    assertTrue(updated[1].hasAttr("open"))
  }

  @Test
  fun `a tap inverts the displayed state only for a known summary and follows it across replies`() {
    val source = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(webDetailsMarkup)).tree
    val spoiler = BlockKind.Html("Spoiler")
    val writes = mutableListOf<Pair<BlockKind, Boolean>>()
    val states = BlockStates(mapOf(spoiler to false)) { kind, open -> writes += kind to open }
    val details = indexWebDetails(source, "Details")
    val sections = LiveSections(details, states)
    sections.toggle("unknown", open = false)
    assertTrue(writes.isEmpty())
    val id = details.tree.freshBody().select("details")[0].attr(DETAIL_KEY)
    sections.toggle(id, open = true)
    assertEquals(listOf<Pair<BlockKind, Boolean>>(spoiler to false), writes)
    sections.toggle(id, open = false)
    val next = "<details><summary>Ledger</summary></details>" +
      "<details><summary><b>Spoiler</b></summary></details>".repeat(2)
    val tree = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(next)).tree
    val saved = BlockStates(writes.toMap()) { _, _ -> }
    val rows = LiveSections(indexWebDetails(tree, "Details"), saved).tree.freshBody().select("details")
    assertEquals(listOf(false, true, true), rows.map { it.hasAttr("open") })
  }

  @Test
  fun `the live page cannot read or change another pages choices even with its real digest`() {
    val source = assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(webDetailsMarkup)).tree
    val states = BlockStates(mapOf(BlockKind.Html("Private") to true, BlockKind.Html("Ledger") to false)) { _, _ ->
      error("A foreign summary reached storage")
    }
    val details = indexWebDetails(source, "Details")
    val input = SectionInput(mutableStateOf(LiveSections(details, states)), SectionToggles.of(motion = null))
    assertEquals(mapOf(sha256Hex("Ledger") to false), input.initial)
    assertFalse(input.latest.value.toggle(sha256Hex("Private"), open = true))
  }

  @HeavyUi
  @Test
  fun `web tier snapshot opens details in remembered state and live host callbacks change no stored state`() =
    runComposeUiTest {
      val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(webDetailsMarkup))
      val renderer = RecordingSnapshotRenderer()
      val liveHost = RecordingLiveWebViewHost()
      val coordinator = LiveWebCoordinator()
      val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
      var toggleCalls = 0

      LiveLibrary.use { library ->
        val chatId = runBlocking { library.startedChat() }
        val repository = library.koin.get<BlockStateRepository>()
        runBlocking {
          repository.setOpen(chatId, BlockKind.Html("Spoiler"), open = true)
          repository.setOpen(chatId, BlockKind.Html("Ledger"), open = false)
        }
        var states by mutableStateOf(
          BlockStates(runBlocking { repository.statesForChat(chatId) }) { _, _ -> toggleCalls++ },
        )

        setContent {
          GlorianaTheme(WidthClass.of(400.dp)) {
            Box(Modifier.size(320.dp, 400.dp)) {
              TestTier2SnapshotMessage(
                rendered = rendered,
                style = GlorianaTheme.type.message,
                color = GlorianaTheme.colors.text,
                contentModifier = Modifier.testTag("web-details-msg"),
                display = WebTierDisplay(blockStates = states),
                renderer = renderer,
                cache = cache,
                liveCoordinator = coordinator,
                liveHost = liveHost,
              )
            }
          }
        }

        waitUntil(timeoutMillis = 5_000L) { renderer.capturedHtml.size == 1 }
        val firstDoc = Ksoup.parse(renderer.capturedHtml[0]).body().select("details")
        assertTrue(firstDoc[0].hasAttr("open"), "Spoiler should open in remembered state")
        assertFalse(firstDoc[1].hasAttr("open"), "Ledger should close in remembered state")

        onNodeWithTag("web-details-msg").performClick()
        waitUntil(timeoutMillis = 5_000L) { liveHost.capturedHtml.size == 1 }
        val liveDetails = Ksoup.parse(liveHost.capturedHtml[0]).body().select("details")
        assertTrue(liveDetails[0].hasAttr("open"), "Live view should open Spoiler in remembered state")
        assertFalse(liveDetails[1].hasAttr("open"), "Live view should close Ledger in remembered state")

        val expected = mapOf<BlockKind, Boolean>(
          BlockKind.Html("Spoiler") to true,
          BlockKind.Html("Ledger") to false,
        )
        assertEquals(0, toggleCalls)
        assertEquals(expected, runBlocking { repository.statesForChat(chatId) })

        coordinator.clear()
        runBlocking { repository.setOpen(chatId, BlockKind.Html("Spoiler"), open = false) }
        states = BlockStates(runBlocking { repository.statesForChat(chatId) }) { _, _ -> toggleCalls++ }
        waitUntil(timeoutMillis = 5_000L) { renderer.capturedHtml.size == 2 }
        val secondDoc = Ksoup.parse(renderer.capturedHtml[1]).body().select("details")
        assertFalse(secondDoc[0].hasAttr("open"), "Updated remembered state should invalidate snapshot cache")
        assertFalse(secondDoc[1].hasAttr("open"))
      }
    }
}

private class RecordingSnapshotRenderer : SnapshotRenderer {
  val capturedHtml = mutableListOf<String>()

  override suspend fun render(request: SnapshotRequest): SnapshotResult {
    capturedHtml += request.page.html
    val width = request.environment.widthPx
    return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 120), width, 120, 120))
  }
}

private class RecordingLiveWebViewHost : LiveWebViewHost {
  val capturedHtml = mutableListOf<String>()
  override val isSupported: Boolean = true

  @Composable
  override fun Content(
    request: LiveWebRequest,
    initialHeightPx: Int,
    onStateChange: (LiveWebState) -> Unit,
    onLinkTap: (String) -> Unit,
    modifier: Modifier,
  ) {
    val notify by rememberUpdatedState(onStateChange)
    LaunchedEffect(request.page.html) {
      capturedHtml += request.page.html
      notify(LiveWebState.Loading)
      notify(LiveWebState.Active(javaScriptRunning = false))
      notify(LiveWebState.Active(javaScriptRunning = true))
      notify(LiveWebState.Failed)
      notify(LiveWebState.Active(javaScriptRunning = false))
    }
  }
}
