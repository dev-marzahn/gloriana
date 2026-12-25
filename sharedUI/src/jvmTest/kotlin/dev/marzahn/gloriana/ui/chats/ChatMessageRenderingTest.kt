package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.di.uiModule
import dev.marzahn.gloriana.ui.rendering.pipeline.DisplayRegex
import dev.marzahn.gloriana.ui.rendering.pipeline.DisplayRegexResult
import dev.marzahn.gloriana.ui.rendering.pipeline.GreetingEjsCheck
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.MessageSwipe
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.Tier
import dev.marzahn.gloriana.ui.rendering.pipeline.TierOverrides
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebRequest
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebState
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.link_prompt_open
import dev.marzahn.gloriana.ui.resources.link_prompt_title
import dev.marzahn.gloriana.ui.resources.render_error_ejs
import dev.marzahn.gloriana.ui.testing.allRenderedTexts
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.jetbrains.compose.resources.getString
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val SHORT_SCROLL_PX = 240f
private const val LONG_SCROLL_PX = 3_200f

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ChatMessageRenderingTest {
  private fun ComposeUiTest.showChat(
    messages: List<ShownMessage>,
    rendering: MessageRendering = MessageRendering(),
  ) {
    val ui = ChatUi(ChatPageState.Shown(testChatPage(messages)), note = null, ask = null, work = MessageWorkUi.Idle)
    val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
    setContent {
      Box(Modifier.size(400.dp, 800.dp)) {
        GlorianaTheme(WidthClass.of(400.dp)) {
          ChatContent(
            ui,
            ComposerInput(TextFieldState(), emptyList(), emptyFlow()),
            closed,
            testChatScreenActions,
            rememberChatTimes(),
            rendering = rendering,
          )
        }
      }
    }
  }

  @HeavyUi
  @Test
  fun `a task-list message reads Done and Not done and strips raw markup for a screen reader`() = runComposeUiTest {
    val taskMessage = shownMessage(
      Uuid.random(),
      byUser = false,
      text = listOf("**Harbour**", "", "- [x] Stamp the pass", "- [ ] Pay the ferryman").joinToString("\n"),
      look = MessageLook.Complete,
    )
    showChat(listOf(taskMessage))

    val node = onNode(hasContentDescription("Done Stamp the pass", substring = true))
    node.assertExists()
    val description = node.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString(" ")
    assertTrue(description.contains("Not done Pay the ferryman"), "missing Not done in: $description")
    assertTrue(description.contains("Harbour"), "missing Harbour in: $description")
    assertTrue(!description.contains("[x]") && !description.contains("**"), "raw markup leaked: $description")
  }

  @HeavyUi
  @Test
  fun `chat messages route through MessagePipeline for display regex`() = runComposeUiTest {
    val pipeline = MessagePipeline(
      displayRegex = DisplayRegex { swipe, _ -> DisplayRegexResult.Applied(swipe.text.replace("OLD", "NEW")) },
    )
    val msg = shownMessage(Uuid.random(), byUser = false, text = "Marker OLD here", look = MessageLook.Complete)
    showChat(listOf(msg), rendering = MessageRendering(pipeline = pipeline))
    waitUntil(timeoutMillis = 5_000L) {
      onAllNodes(hasText("Marker NEW here"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    onNodeWithText("Marker NEW here", useUnmergedTree = true).assertExists()
  }

  @HeavyUi
  @Test
  fun `rows a short scroll brings back on screen are still rendered and never show raw markup`() = runComposeUiTest {
    val renders = CompletableDeferred<Unit>()
    var rendersHeld = false
    val pipeline = MessagePipeline(
      displayRegex = DisplayRegex { swipe, _ ->
        if (rendersHeld) renders.await()
        DisplayRegexResult.Applied(swipe.text)
      },
    )
    val messages = (1..60).map { n ->
      shownMessage(Uuid.random(), byUser = n % 2 == 0, text = "**Line $n**", look = MessageLook.Complete)
    }
    showChat(messages, rendering = MessageRendering(pipeline = pipeline))
    waitUntil(timeoutMillis = 5_000L) {
      onAllNodes(hasText("Line 60", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    repeat(3) {
      scrollBy(SHORT_SCROLL_PX)
      waitForIdle()
    }
    val newestBefore = onScreenLines().keys.max()

    rendersHeld = true
    scrollBy(-SHORT_SCROLL_PX)
    waitForIdle()

    val shown = onScreenLines()
    assertTrue(shown.keys.max() > newestBefore + 2, "the list did not scroll back: $shown")
    assertTrue(shown.values.none { "**" in it }, "raw markup on screen: $shown")
    renders.complete(Unit)
  }

  @HeavyUi
  @Test
  fun `rows a long scroll composes for the first time draw nothing until rendered, never raw markup`() =
    runComposeUiTest {
      val renders = CompletableDeferred<Unit>()
      var rendersHeld = false
      val pipeline = MessagePipeline(
        displayRegex = DisplayRegex { swipe, _ ->
          if (rendersHeld) renders.await()
          DisplayRegexResult.Applied(swipe.text)
        },
      )
      val messages = (1..120).map { n ->
        shownMessage(Uuid.random(), byUser = n % 2 == 0, text = "**Line $n**", look = MessageLook.Complete)
      }
      showChat(messages, rendering = MessageRendering(pipeline = pipeline))
      waitUntil(timeoutMillis = 5_000L) {
        onAllNodes(hasText("Line 120", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
      }
      val oldestBefore = onScreenLines().keys.min()

      rendersHeld = true
      scrollBy(LONG_SCROLL_PX)
      waitForIdle()

      val pending = onScreenLines()
      assertTrue(pending.values.none { "**" in it }, "raw markup on screen: $pending")
      renders.complete(Unit)
      waitUntil(timeoutMillis = 5_000L) { onScreenLines().isNotEmpty() }
      val rendered = onScreenLines()
      assertTrue(rendered.keys.max() < oldestBefore - 2, "the list did not scroll past the composed rows: $rendered")
      assertTrue(rendered.values.none { "**" in it }, "raw markup after rendering: $rendered")
    }

  private fun ComposeUiTest.scrollBy(olderPx: Float) {
    onNode(hasScrollToIndexAction()).performSemanticsAction(SemanticsActions.ScrollBy) { val _ = it(0f, olderPx) }
  }

  private fun ComposeUiTest.onScreenLines(): Map<Int, String> {
    val list = onNode(hasScrollToIndexAction()).getBoundsInRoot()
    return onAllNodes(hasText("Line ", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
      .filter { it.layoutInfo.isPlaced }
      .filter { it.boundsInRoot.bottom > list.top.value && it.boundsInRoot.top < list.bottom.value }
      .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }
      .associateBy { text -> text.filter(Char::isDigit).toInt() }
  }

  @HeavyUi
  @Test
  fun `streaming keeps the previous render while the next chunk renders instead of flashing raw markup`() =
    runComposeUiTest {
      val secondChunkGate = CompletableDeferred<Unit>()
      val pipeline = MessagePipeline(
        displayRegex = DisplayRegex { swipe, _ ->
          if ("more" in swipe.text) secondChunkGate.await()
          DisplayRegexResult.Applied(swipe.text)
        },
        dispatcher = UnconfinedTestDispatcher(),
      )
      val id = Uuid.random()
      var currentMessage by mutableStateOf(
        shownMessage(id, byUser = false, text = "**Bold** first", look = MessageLook.Writing),
      )
      setContent {
        val ui = ChatUi(ChatPageState.Shown(testChatPage(listOf(currentMessage))), null, null, MessageWorkUi.Idle)
        val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
        Box(Modifier.size(400.dp, 800.dp)) {
          GlorianaTheme(WidthClass.of(400.dp)) {
            ChatContent(
              ui,
              ComposerInput(TextFieldState(), emptyList(), emptyFlow()),
              closed,
              testChatScreenActions,
              rememberChatTimes(),
              rendering = MessageRendering(pipeline = pipeline),
            )
          }
        }
      }
      waitForIdle()
      onNodeWithText("Bold first", substring = true, useUnmergedTree = true).assertExists()

      currentMessage = currentMessage.copy(text = "**Bold** first and *more*")
      waitForIdle()

      onNodeWithText("Bold first", substring = true, useUnmergedTree = true).assertExists()
      onAllNodes(hasText("**Bold**", substring = true), useUnmergedTree = true).assertCountEquals(0)

      secondChunkGate.complete(Unit)
      waitForIdle()
      onNodeWithText("Bold first and more", substring = true, useUnmergedTree = true).assertExists()
    }

  @HeavyUi
  @Test
  fun `an edited or swiped message never draws or speaks the previous render while re-rendering`() =
    runComposeUiTest {
      val editGate = CompletableDeferred<Unit>()
      val pipeline = MessagePipeline(
        displayRegex = DisplayRegex { swipe, _ ->
          if ("New" in swipe.text) editGate.await()
          DisplayRegexResult.Applied(swipe.text)
        },
        dispatcher = UnconfinedTestDispatcher(),
      )
      val id = Uuid.random()
      var currentMessage by mutableStateOf(
        shownMessage(id, byUser = false, text = "**Old** text", look = MessageLook.Complete),
      )
      setContent {
        val ui = ChatUi(ChatPageState.Shown(testChatPage(listOf(currentMessage))), null, null, MessageWorkUi.Idle)
        val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
        Box(Modifier.size(400.dp, 800.dp)) {
          GlorianaTheme(WidthClass.of(400.dp)) {
            ChatContent(
              ui,
              ComposerInput(TextFieldState(), emptyList(), emptyFlow()),
              closed,
              testChatScreenActions,
              rememberChatTimes(),
              rendering = MessageRendering(pipeline = pipeline),
            )
          }
        }
      }
      waitForIdle()
      onNodeWithText("Old text", useUnmergedTree = true).assertExists()

      currentMessage = currentMessage.copy(text = "**New** text")
      waitForIdle()

      onAllNodes(hasText("Old text", substring = true), useUnmergedTree = true).assertCountEquals(0)
      onAllNodes(hasContentDescription("Old text", substring = true)).assertCountEquals(0)
      onNodeWithText("**New** text", useUnmergedTree = true).assertExists()

      editGate.complete(Unit)
      waitForIdle()
      onNodeWithText("New text", useUnmergedTree = true).assertExists()
      onNode(hasContentDescription("New text", substring = true)).assertExists()
    }

  @Test
  fun `the Koin-built MessagePipeline uses the bound DisplayRegex`() {
    val app = koinApplication {
      allowOverride(true)
      modules(
        uiModule,
        module {
          single<DisplayRegex> {
            DisplayRegex { swipe, _ -> DisplayRegexResult.Applied(swipe.text.replace("BEFORE", "AFTER")) }
          }
          single<TierOverrides> { TierOverrides.None }
          single<GreetingEjsCheck> { GreetingEjsCheck.None }
        },
      )
    }
    try {
      val pipeline = app.koin.get<MessagePipeline>()
      val chat = testChatPage().chat
      val swipe = MessageSwipe(messageId = Uuid.random(), swipeIndex = 0, text = "Hello BEFORE")
      val rendered = assertIs<RenderedMessage.Rendered>(runBlocking { pipeline.render(swipe, chat) })
      assertTrue("Hello AFTER" in rendered.html, "expected bound DisplayRegex to run, got: ${rendered.html}")
    } finally {
      app.close()
    }
  }

  @HeavyUi
  @Test
  fun `tapping a link inside a chat bubble opens the URL prompt and opens the browser on confirm`() = runComposeUiTest {
    val targetUrl = "https://tickets.harbour-ferries.example/night/crossing"
    val opened = mutableListOf<String>()
    val spy = object : UriHandler {
      override fun openUri(uri: String) {
        opened += uri
      }
    }
    val linkMessage = shownMessage(
      Uuid.random(),
      byUser = false,
      text = """<a href="$targetUrl">the ferry page</a>""",
      look = MessageLook.Complete,
    )
    val ui = ChatUi(
      ChatPageState.Shown(testChatPage(listOf(linkMessage))),
      note = null,
      ask = null,
      work = MessageWorkUi.Idle,
    )
    val closed = PanelPlace(standingOpen = false, modalOpen = false, subpage = null)
    val title = runBlocking { getString(Res.string.link_prompt_title) }
    val open = runBlocking { getString(Res.string.link_prompt_open) }

    setContent {
      CompositionLocalProvider(LocalUriHandler provides spy) {
        Box(Modifier.size(900.dp, 800.dp)) {
          GlorianaTheme(WidthClass.of(900.dp)) {
            ChatContent(
              ui,
              ComposerInput(TextFieldState(), emptyList(), emptyFlow()),
              closed,
              testChatScreenActions,
              rememberChatTimes(),
            )
          }
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) {
      onAllNodes(hasText("the ferry page", substring = true), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
    onNodeWithText("the ferry page", substring = true, useUnmergedTree = true).performClick()
    waitForIdle()

    assertEquals(emptyList(), opened)
    onNodeWithText(title).assertExists()
    onNodeWithText(targetUrl).assertExists()

    onNodeWithText(open).performClick()
    waitForIdle()
    assertEquals(listOf(targetUrl), opened)
  }

  @HeavyUi
  @Test
  fun `broken EJS greeting shows the EJS error line and leaves its text as written`() = runComposeUiTest {
    val messageId = Uuid.random()
    val rawGreeting = "<% if (true { %>Unclosed EJS condition in greeting."
    val pipeline = MessagePipeline(
      dispatcher = UnconfinedTestDispatcher(),
      greetingEjs = { text, _ -> "<%" in text },
    )
    val errorLine = runBlocking { getString(Res.string.render_error_ejs) }

    showChat(
      messages = listOf(
        shownMessage(messageId, byUser = false, text = rawGreeting, look = MessageLook.Complete).copy(position = 0L),
      ),
      rendering = MessageRendering(pipeline = pipeline),
    )

    onNode(hasContentDescription(rawGreeting, substring = true)).assertExists()
    onNodeWithText(errorLine, useUnmergedTree = true).assertExists()
  }

  @HeavyUi
  @Test
  fun `entering select mode deactivates a live web-tier message and tapping it toggles selection`() = runComposeUiTest {
    val firstId = Uuid.random()
    val secondId = Uuid.random()
    val webMarkup = "<style>.card{display:grid;}</style><div class=\"card\">Harbour</div>"
    val coordinator = LiveWebCoordinator()
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val pipeline = MessagePipeline(dispatcher = UnconfinedTestDispatcher())
    val intents = mutableListOf<MessageIntent>()
    val koinApp = fakeWebTierKoinApp(cache)
    val messages = listOf(
      shownMessage(firstId, byUser = false, text = "First message", look = MessageLook.Complete),
      shownMessage(secondId, byUser = false, text = webMarkup, look = MessageLook.Complete),
    )
    var selection by mutableStateOf<Selection?>(null)
    val actions = testChatScreenActions.copy(messages = testBubbleActions.copy(on = { intents += it }))

    try {
      setContent {
        val ui = ChatUi(
          ChatPageState.Shown(testChatPage(messages)),
          note = null,
          ask = null,
          work = MessageWorkUi.Idle.copy(selection = selection),
        )
        KoinIsolatedContext(koinApp) {
          Box(Modifier.size(400.dp, 800.dp)) {
            GlorianaTheme(WidthClass.of(400.dp)) {
              ChatContent(
                ui,
                ComposerInput(TextFieldState(), emptyList(), emptyFlow()),
                PanelPlace(standingOpen = false, modalOpen = false, subpage = null),
                actions,
                rememberChatTimes(),
                rendering = MessageRendering(pipeline = pipeline, liveCoordinator = coordinator),
              )
            }
          }
        }
      }

      waitUntil(timeoutMillis = 10_000L) { runBlocking { cache.entryCount() } == 1 }
      waitForIdle()
      onNode(hasContentDescription("Harbour", substring = true), useUnmergedTree = true).performClick()
      waitUntil(timeoutMillis = 10_000L) { coordinator.activeToken.value != null }
      waitForIdle()

      selection = Selection(setOf(firstId), firstId)
      waitUntil(timeoutMillis = 10_000L) { coordinator.activeToken.value == null }
      waitForIdle()

      onNode(hasContentDescription("Harbour", substring = true), useUnmergedTree = true).performClick()
      waitForIdle()

      assertEquals<List<MessageIntent>>(listOf(MessageIntent.Toggle(secondId)), intents)
      assertNull(coordinator.activeToken.value)
    } finally {
      koinApp.close()
    }
  }

  @HeavyUi
  @Test
  fun `chat messages draw native and real web-tier messages with no debug tier label`() = runComposeUiTest {
    val nativeId = Uuid.random()
    val webId = Uuid.random()
    val nativeText = "Hello **world**"
    val webMarkup = "<style>.card{display:grid;}</style><div class=\"card\">Harbour</div>"
    val cache = SnapshotCache(maxBytes = 10L * 1_024L * 1_024L)
    val pipeline = MessagePipeline(dispatcher = UnconfinedTestDispatcher())
    val koinApp = fakeWebTierKoinApp(cache)
    val messages = listOf(
      shownMessage(nativeId, byUser = false, text = nativeText, look = MessageLook.Complete),
      shownMessage(webId, byUser = false, text = webMarkup, look = MessageLook.Complete),
    )
    val page = testChatPage(messages)
    val nativeRendered = assertIs<RenderedMessage.Rendered>(
      runBlocking { pipeline.render(MessageSwipe(nativeId, 0, nativeText), page.chat) },
    )
    val webRendered = assertIs<RenderedMessage.Rendered>(
      runBlocking { pipeline.render(MessageSwipe(webId, 0, webMarkup), page.chat) },
    )
    assertEquals(Tier.Native, nativeRendered.tier)
    assertEquals(Tier.Web, webRendered.tier)

    try {
      setContent {
        KoinIsolatedContext(koinApp) {
          Box(Modifier.size(400.dp, 800.dp)) {
            GlorianaTheme(WidthClass.of(400.dp)) {
              ChatMessages(
                page = page,
                work = MessageWorkUi.Idle,
                actions = testBubbleActions,
                list = rememberLazyListState(),
                rendering = MessageRendering(pipeline = pipeline),
              )
            }
          }
        }
      }

      waitUntil(timeoutMillis = 10_000L) { runBlocking { cache.entryCount() } == 1 }
      waitForIdle()

      onNode(hasContentDescription("Harbour", substring = true), useUnmergedTree = true).assertExists()
      assertEquals(listOf("Hello world"), allRenderedTexts())
    } finally {
      koinApp.close()
    }
  }

  private fun fakeWebTierKoinApp(cache: SnapshotCache) = koinApplication {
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
        val width = request.environment.widthPx
        return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, 96), width, 96, 96))
      }
    }
    modules(
      module {
        single<SnapshotRenderer> { renderer }
        single { cache }
        single<LiveWebViewHost> { host }
      },
    )
  }
}
