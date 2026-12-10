package dev.marzahn.gloriana.ui.rendering.pipeline

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.ui.rendering.tree.MAX_NESTING
import dev.marzahn.gloriana.ui.rendering.tree.ParseFailureReason
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val TestChat = Chat(
  id = Uuid.parse("00000000-0000-4000-8000-000000000001"),
  title = "Test chat",
  characterIds = listOf(Uuid.parse("00000000-0000-4000-8000-000000000002")),
  personaId = Uuid.parse("00000000-0000-4000-8000-000000000003"),
  presetId = Uuid.parse("00000000-0000-4000-8000-000000000004"),
  connectionId = null,
)

private val MessageA = Uuid.parse("00000000-0000-4000-8000-000000000010")
private val MessageB = Uuid.parse("00000000-0000-4000-8000-000000000011")

private class MutableTierOverrides(
  val messageOverrides: MutableMap<Uuid, Tier> = mutableMapOf(),
  val chatOverrides: MutableMap<Uuid, Tier> = mutableMapOf(),
) : TierOverrides {
  override suspend fun messageOverride(messageId: Uuid): Tier? = messageOverrides[messageId]

  override suspend fun chatOverride(chatId: Uuid): Tier? = chatOverrides[chatId]
}

class MessagePipelineTest {
  @Test
  fun `tier cache hits for the same hash, recomputes on change, and evicts lru`() = runTest {
    var calls = 0
    val cache = TierCache(maxEntries = 1)
    val keyA = SwipeKey(MessageA, 0)
    val keyB = SwipeKey(MessageB, 0)

    val first = cache.getOrClassify(keyA, "hash-1") {
      calls++
      Tier.Native
    }
    assertEquals(TierCacheLookup(Tier.Native, fromCache = false), first)
    assertEquals(1, calls)

    val hit = cache.getOrClassify(keyA, "hash-1") {
      calls++
      Tier.Web
    }
    assertEquals(TierCacheLookup(Tier.Native, fromCache = true), hit)
    assertEquals(1, calls)

    val changed = cache.getOrClassify(keyA, "hash-2") {
      calls++
      Tier.Web
    }
    assertEquals(TierCacheLookup(Tier.Web, fromCache = false), changed)
    assertEquals(2, calls)

    cache.getOrClassify(keyB, "hash-b") {
      calls++
      Tier.Native
    }
    val afterEviction = cache.getOrClassify(keyA, "hash-2") {
      calls++
      Tier.Web
    }
    assertFalse(afterEviction.fromCache)
    assertEquals(4, calls)
  }

  @Test
  fun `concurrent cache lookups for the same swipe classify once`() = runTest {
    var calls = 0
    val cache = TierCache()
    val key = SwipeKey(MessageA, 0)

    val results = List(4) {
      async {
        cache.getOrClassify(key, "same-hash") {
          calls++
          Tier.Web
        }
      }
    }.awaitAll()

    assertEquals(1, calls)
    assertTrue(results.all { it.tier == Tier.Web })
    assertEquals(1, results.count { !it.fromCache })
    assertEquals(3, results.count { it.fromCache })
  }

  @Test
  fun `same html keeps its cached tier and a change recomputes it`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val cache = TierCache()
    val pipeline = MessagePipeline(cache = cache, dispatcher = dispatcher)

    val swipe = MessageSwipe(messageId = MessageA, swipeIndex = 0, text = "**Hello**")
    val first = assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, TestChat))
    val second = assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, TestChat))

    assertEquals(Tier.Native, first.tier)
    assertEquals(first.tier, second.tier)
    assertEquals(first.htmlHash, second.htmlHash)
    assertTrue(cache.getOrClassify(swipe.key, first.htmlHash) { Tier.Web }.fromCache)

    val changed = assertIs<RenderedMessage.Rendered>(
      pipeline.render(swipe.copy(text = "<style>p{color:red}</style><p>Hello</p>"), TestChat),
    )
    assertEquals(Tier.Web, changed.tier)
    assertNotEquals(first.htmlHash, changed.htmlHash)
    assertTrue(cache.getOrClassify(swipe.key, changed.htmlHash) { Tier.Native }.fromCache)
  }

  @Test
  fun `message override wins over chat override and both win over classified tier`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val overrides = MutableTierOverrides()
    val pipeline = MessagePipeline(overrides = overrides, dispatcher = dispatcher)
    val swipe = MessageSwipe(messageId = MessageA, swipeIndex = 0, text = "Plain prose")

    assertEquals(Tier.Native, assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, TestChat)).tier)

    overrides.chatOverrides[TestChat.id] = Tier.Web
    val withChatOverride = assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, TestChat))
    assertEquals(Tier.Web, withChatOverride.tier)
    assertEquals(Tier.Native, withChatOverride.classifiedTier)

    overrides.messageOverrides[MessageA] = Tier.Native
    val withMessageOverride = assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, TestChat))
    assertEquals(Tier.Native, withMessageOverride.tier)

    overrides.messageOverrides.remove(MessageA)
    overrides.chatOverrides.remove(TestChat.id)
    assertEquals(Tier.Native, assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, TestChat)).tier)
  }

  @Test
  fun `different swipes of the same message cache independently`() = runTest {
    val pipeline = MessagePipeline(dispatcher = StandardTestDispatcher(testScheduler))
    val nativeSwipe = MessageSwipe(messageId = MessageA, swipeIndex = 0, text = "Plain")
    val webSwipe = MessageSwipe(messageId = MessageA, swipeIndex = 1, text = "<script>x()</script>")

    assertEquals(Tier.Native, assertIs<RenderedMessage.Rendered>(pipeline.render(nativeSwipe, TestChat)).tier)
    assertEquals(Tier.Web, assertIs<RenderedMessage.Rendered>(pipeline.render(webSwipe, TestChat)).tier)
  }

  @Test
  fun `display regex runs before markdown and can move a message to tier 2`() = runTest {
    val regex = DisplayRegex { swipe, _ ->
      DisplayRegexResult.Applied(swipe.text.replace("[card]", "<div style=\"display: flex\">card</div>"))
    }
    val pipeline = MessagePipeline(displayRegex = regex, dispatcher = StandardTestDispatcher(testScheduler))
    val swipe = MessageSwipe(messageId = MessageA, swipeIndex = 0, text = "Here is [card]")

    val rendered = assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, TestChat))
    assertEquals(Tier.Web, rendered.tier)
    assertEquals("Here is [card]", rendered.rawText)
  }

  @Test
  fun `display regex failure returns typed error and raw text as written`() = runTest {
    val failingRegex = DisplayRegex { _, _ -> DisplayRegexResult.Failed("Invalid pattern") }
    val pipeline = MessagePipeline(displayRegex = failingRegex, dispatcher = StandardTestDispatcher(testScheduler))
    val swipe = MessageSwipe(messageId = MessageA, swipeIndex = 0, text = "*raw text*")

    val rendered = assertIs<RenderedMessage.Failed>(pipeline.render(swipe, TestChat))
    assertEquals(RenderFailure.RegexFailed("Invalid pattern"), rendered.failure)
    assertEquals("*raw text*", rendered.rawText)
  }

  @Test
  fun `throwing display regex returns typed error and raw text as written`() = runTest {
    val throwingRegex = DisplayRegex { _, _ -> error("boom") }
    val pipeline = MessagePipeline(displayRegex = throwingRegex, dispatcher = StandardTestDispatcher(testScheduler))
    val swipe = MessageSwipe(messageId = MessageA, swipeIndex = 0, text = "raw")

    val rendered = assertIs<RenderedMessage.Failed>(pipeline.render(swipe, TestChat))
    assertEquals(RenderFailure.RegexFailed("boom"), rendered.failure)
    assertEquals("raw", rendered.rawText)
  }

  @Test
  fun `regex output change invalidates cached tier for the same swipe`() = runTest {
    var injectStyle = false
    val regex = DisplayRegex { swipe, _ ->
      val text = if (injectStyle) "<style>p{color:red}</style>${swipe.text}" else swipe.text
      DisplayRegexResult.Applied(text)
    }
    val pipeline = MessagePipeline(displayRegex = regex, dispatcher = StandardTestDispatcher(testScheduler))
    val swipe = MessageSwipe(messageId = MessageA, swipeIndex = 0, text = "Hello")

    assertEquals(Tier.Native, assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, TestChat)).tier)

    injectStyle = true
    assertEquals(Tier.Web, assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, TestChat)).tier)
  }

  @Test
  fun `parse failure returns typed error and raw text as written`() = runTest {
    val pipeline = MessagePipeline(dispatcher = StandardTestDispatcher(testScheduler))
    val raw = "> ".repeat(MAX_NESTING + 5) + "too deep"
    val swipe = MessageSwipe(messageId = MessageA, swipeIndex = 0, text = raw)

    val rendered = assertIs<RenderedMessage.Failed>(pipeline.render(swipe, TestChat))
    assertEquals(RenderFailure.ParseFailed(ParseFailureReason.NestingTooDeep), rendered.failure)
    assertEquals(raw, rendered.rawText)
  }

  @Test
  fun `good and broken display scripts keep good output and report broken error`() = runTest {
    val regex = DisplayRegex { swipe, _ ->
      DisplayRegexResult.Applied(
        text = swipe.text.replace("[card]", "<b>card</b>"),
        errors = listOf("Broken: SyntaxError"),
      )
    }
    val pipeline = MessagePipeline(displayRegex = regex, dispatcher = StandardTestDispatcher(testScheduler))
    val swipe = MessageSwipe(messageId = MessageA, swipeIndex = 0, text = "Here is [card]")

    val rendered = assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, TestChat))
    assertEquals(Tier.Native, rendered.tier)
    assertTrue("<b>card</b>" in rendered.html, rendered.html)
    assertEquals(listOf("Broken: SyntaxError"), rendered.regexErrors)
    assertEquals("Here is [card]", rendered.rawText)
  }

  @Test
  fun `empty message renders as native without failure`() = runTest {
    val pipeline = MessagePipeline(dispatcher = StandardTestDispatcher(testScheduler))
    val swipe = MessageSwipe(messageId = MessageA, swipeIndex = 0, text = "")
    val rendered = assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, TestChat))
    assertEquals(Tier.Native, rendered.tier)
  }

  @Test
  fun `broken EJS greeting fails on a fresh pipeline while non-greeting renders normally`() = runTest {
    val raw = "<% if (true { %>Unclosed EJS condition in greeting."
    val pipeline = MessagePipeline(
      dispatcher = StandardTestDispatcher(testScheduler),
      greetingEjs = { text, _ -> "<%" in text },
    )
    val greeting = MessageSwipe(messageId = MessageA, swipeIndex = 0, text = raw, isGreeting = true)
    val nonGreeting = MessageSwipe(messageId = MessageB, swipeIndex = 0, text = raw, isGreeting = false)

    val failed = assertIs<RenderedMessage.Failed>(pipeline.render(greeting, TestChat))
    assertEquals(RenderFailure.EjsFailed, failed.failure)
    assertEquals(raw, failed.rawText)

    val normal = assertIs<RenderedMessage.Rendered>(pipeline.render(nonGreeting, TestChat))
    assertEquals(Tier.Native, normal.tier)
  }
}
