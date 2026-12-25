package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.MessageSwipe
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.sha256Hex
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebRequest
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebState
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SummaryRow
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.reasoning_streaming
import dev.marzahn.gloriana.ui.resources.reasoning_title
import dev.marzahn.gloriana.ui.testing.textLayout
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.jetbrains.compose.resources.getString
import org.koin.compose.KoinIsolatedContext
import org.koin.core.KoinApplication
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val SNAPSHOT_WIDTH = 400
private const val SNAPSHOT_HEIGHT = 96
private const val SUMMARY_HEIGHT = 48f

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
@HeavyUi
class MessageBubbleTest {
  private val pipeline = MessagePipeline(dispatcher = UnconfinedTestDispatcher())
  private val page = testChatPage()

  private class Rig(message: ShownMessage, openBlocks: Map<BlockKind, Boolean> = emptyMap()) {
    var message by mutableStateOf(message)
    var blockStates by mutableStateOf(openBlocks)
    val toggles = mutableListOf<Pair<BlockKind, Boolean>>()
    var muted = Color.Unspecified
  }

  private fun streamingReply(text: String, reasoning: String) =
    shownMessage(Uuid.random(), byUser = false, text = text, look = MessageLook.Writing).copy(reasoning = reasoning)

  private fun completeReply(text: String, reasoning: String = "", hidden: Boolean = false) =
    shownMessage(Uuid.random(), byUser = false, text = text, look = MessageLook.Complete)
      .copy(reasoning = reasoning, hidden = hidden)

  private fun render(message: ShownMessage): RenderedMessage =
    runBlocking { pipeline.render(MessageSwipe(message.id, 0, message.text), page.chat) }

  private fun ComposeUiTest.show(rig: Rig, koin: KoinApplication? = null) {
    setContent {
      val shown = rig.message
      val actions = testBubbleActions.copy(
        onSetBlockOpen = { block ->
          val toggle = block.kind to block.open
          rig.toggles += toggle
          rig.blockStates = rig.blockStates + toggle
        },
      )
      val context = BubbleContext(
        speakerName = "Ada",
        page = page.copy(messages = listOf(shown), display = ChatDisplayState(blockStates = rig.blockStates)),
        work = MessageWorkUi.Idle,
        maxWidth = 360.dp,
        latestCharacterMessageId = null,
        actions = actions,
        copy = {},
      )
      val rendered = remember(shown.text) { render(shown) }
      GlorianaTheme(WidthClass.of(400.dp)) {
        rig.muted = GlorianaTheme.colors.textMuted
        InKoin(koin) {
          Box(Modifier.size(400.dp, 800.dp)) {
            MessageBubble(shown, rendered, context, selected = false, editing = null)
          }
        }
      }
    }
    waitForIdle()
  }

  @Composable
  private fun InKoin(koin: KoinApplication?, content: @Composable () -> Unit) {
    if (koin == null) content() else KoinIsolatedContext(koin, content)
  }

  private fun ComposeUiTest.cursors() =
    onAllNodes(hasTestTag(STREAMING_CURSOR_TAG), useUnmergedTree = true)

  private fun ComposeUiTest.assertCursorEndsText(text: String) {
    val cursor = cursors().fetchSemanticsNodes().single().boundsInRoot
    val line = onNodeWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue(
      cursor.center.y in line.top..line.bottom && cursor.left >= line.left,
      "cursor $cursor should sit in the line of \"$text\" $line",
    )
  }

  private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult = fetchSemanticsNode().textLayout()

  private fun sectionButton(title: String) =
    SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and hasText(title)

  @Test
  fun `open reasoning that is streaming ends with the cursor and the body draws none`() = runComposeUiTest {
    val rig = Rig(streamingReply(text = "", reasoning = "Weighing the tide"), mapOf(BlockKind.Reasoning to true))
    show(rig)

    assertCursorEndsText("Weighing the tide")
  }

  @Test
  fun `the cursor moves from open reasoning to the first reply text`() = runComposeUiTest {
    val reasoningTitle = runBlocking { getString(Res.string.reasoning_title) }
    val reasoningStreaming = runBlocking { getString(Res.string.reasoning_streaming) }
    val rig = Rig(streamingReply(text = "", reasoning = "Weighing the tide"), mapOf(BlockKind.Reasoning to true))
    show(rig)
    onNodeWithText(reasoningStreaming, useUnmergedTree = true).assertExists()
    assertCursorEndsText("Weighing the tide")

    rig.message = rig.message.copy(text = "The tide turns")
    waitForIdle()

    assertCursorEndsText("The tide turns")
    onNodeWithText(reasoningTitle, useUnmergedTree = true).assertExists()
  }

  @Test
  fun `the cursor moves from the folded reasoning title to the first reply text`() = runComposeUiTest {
    val rig = Rig(streamingReply(text = "", reasoning = "Weighing the tide"))
    show(rig)

    assertCursorEndsText(runBlocking { getString(Res.string.reasoning_streaming) })

    rig.message = rig.message.copy(text = "The tide turns")
    waitForIdle()

    assertCursorEndsText("The tide turns")
  }

  @Test
  fun `a reply that is waiting with no reasoning still shows its cursor`() = runComposeUiTest {
    show(Rig(streamingReply(text = "", reasoning = "")))

    cursors().assertCountEquals(1)
  }

  @Test
  fun `hidden reasoning takes the hidden body's muted text and highlights`() = runComposeUiTest {
    val rig = Rig(
      completeReply(text = "Body line", reasoning = "Plain thought \"quoted aside\"", hidden = true),
      mapOf(BlockKind.Reasoning to true),
    )
    show(rig)

    val thought = onNodeWithText("Plain thought", substring = true, useUnmergedTree = true).textLayout()
    val reasoningTitle = runBlocking { getString(Res.string.reasoning_title) }
    val label = onNodeWithText(reasoningTitle, useUnmergedTree = true).textLayout()
    val highlighted = thought.layoutInput.text.spanStyles.map { it.item.color }.filter { it != Color.Unspecified }

    assertEquals(rig.muted, thought.layoutInput.style.color)
    assertEquals(rig.muted, label.layoutInput.style.color)
    assertTrue(highlighted.isNotEmpty(), "the quoted aside should carry a highlight")
    assertTrue(highlighted.all { it == rig.muted }, "highlights $highlighted should all be ${rig.muted}")
  }

  @Test
  fun `nested native section titles keep the message size while the detail text stays smaller`() = runComposeUiTest {
    val rig = Rig(
      completeReply(
        "<p>Plain line</p><details><summary>Outer</summary><p>Outer body</p>" +
          "<details><summary>Inner</summary><p>Inner body</p></details></details>",
      ),
      mapOf(BlockKind.Html("Outer") to true, BlockKind.Html("Inner") to true),
    )
    show(rig)

    val (message, outerTitle, innerTitle, outerDetail, innerDetail) =
      listOf("Plain line", "Outer", "Inner", "Outer body", "Inner body").map { words ->
        val style = onNodeWithText(words, useUnmergedTree = true).textLayout().layoutInput.style
        style.fontSize to style.lineHeight
      }
    assertEquals(message, outerTitle, "the outer title reads at the message size")
    assertEquals(message, innerTitle, "the inner title reads at the message size")
    assertTrue(outerDetail.first < message.first, "detail text $outerDetail is not smaller than the message $message")
    assertEquals(outerDetail, innerDetail, "nesting must not shrink the detail text again")
  }

  @Test
  fun `a native section toggles through the merged accessibility tree`() = runComposeUiTest {
    val collapsed = runBlocking { getString(Res.string.details_collapsed) }
    val expanded = runBlocking { getString(Res.string.details_expanded) }
    val rig = Rig(completeReply("<details><summary>Clues</summary><p>Muddy boots</p></details>"))
    show(rig)

    onNode(sectionButton("Clues") and hasStateDescription(collapsed)).performSemanticsAction(SemanticsActions.OnClick)
    waitForIdle()

    assertEquals(listOf<Pair<BlockKind, Boolean>>(BlockKind.Html("Clues") to true), rig.toggles)
    onNode(sectionButton("Clues") and hasStateDescription(expanded)).assertExists()
    onNodeWithText("Muddy boots").assertExists()
    onAllNodes(hasContentDescription("Muddy boots", substring = true)).assertCountEquals(0)

    onNode(sectionButton("Clues")).performSemanticsAction(SemanticsActions.OnClick)
    waitForIdle()

    onNode(sectionButton("Clues") and hasStateDescription(collapsed)).assertExists()
    onAllNodes(hasText("Muddy boots")).assertCountEquals(0)
  }

  @Test
  fun `a snapshot section toggles through the merged accessibility tree`() = runComposeUiTest {
    val collapsed = runBlocking { getString(Res.string.details_collapsed) }
    val rig = Rig(
      completeReply(
        "<style>.card{display:grid;}</style><div class=\"card\">Harbour</div>" +
          "<details><summary>Clues</summary><p>Muddy boots</p></details>",
      ),
    )
    val koin = snapshotKoinApp(summaryTitle = "Clues")
    try {
      show(rig, koin)
      val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and
        hasContentDescription("Clues") and hasStateDescription(collapsed)
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }

      onNode(button).performSemanticsAction(SemanticsActions.OnClick)
      waitForIdle()

      assertEquals(listOf<Pair<BlockKind, Boolean>>(BlockKind.Html("Clues") to true), rig.toggles)
      onNode(hasContentDescription("Ada", substring = true)).assertExists()
    } finally {
      koin.close()
    }
  }

  private fun snapshotKoinApp(summaryTitle: String) = koinApplication {
    val host = object : LiveWebViewHost {
      override val isSupported: Boolean = true

      @Composable
      override fun Content(
        request: LiveWebRequest,
        initialHeightPx: Int,
        onStateChange: (LiveWebState) -> Unit,
        onLinkTap: (String) -> Unit,
        modifier: Modifier,
      ) = Unit
    }
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        val summary = SummaryRow(
          id = sha256Hex(summaryTitle),
          open = false,
          bounds = Rect(0f, 0f, SNAPSHOT_WIDTH.toFloat(), SUMMARY_HEIGHT),
          row = 0,
        )
        val bitmap = SnapshotBitmap(
          image = ImageBitmap(SNAPSHOT_WIDTH, SNAPSHOT_HEIGHT),
          widthPx = SNAPSHOT_WIDTH,
          heightPx = SNAPSHOT_HEIGHT,
          contentHeightPx = SNAPSHOT_HEIGHT,
          summaries = listOf(summary),
        )
        return SnapshotResult.Ready(bitmap)
      }
    }
    modules(
      module {
        single<SnapshotRenderer> { renderer }
        single { SnapshotCache(maxBytes = 10L * 1_024L * 1_024L) }
        single<LiveWebViewHost> { host }
      },
    )
  }
}
