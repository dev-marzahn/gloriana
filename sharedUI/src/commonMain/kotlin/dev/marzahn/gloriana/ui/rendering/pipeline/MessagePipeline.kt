package dev.marzahn.gloriana.ui.rendering.pipeline

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.ui.rendering.tree.ParseFailureReason
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

data class MessageSwipe(
  val messageId: Uuid,
  val swipeIndex: Int,
  val text: String,
  val isGreeting: Boolean = false,
) {
  val key: SwipeKey get() = SwipeKey(messageId = messageId, swipeIndex = swipeIndex)

  companion object {
    fun from(message: ChatMessage): MessageSwipe = MessageSwipe(
      messageId = message.id,
      swipeIndex = message.shown.index,
      text = message.shown.text,
      isGreeting = message.isGreeting,
    )
  }
}

fun interface GreetingEjsCheck {
  suspend fun hasError(text: String, chat: Chat): Boolean

  companion object {
    val None = GreetingEjsCheck { _, _ -> false }
  }
}

sealed interface RenderFailure {
  data object EjsFailed : RenderFailure

  data class RegexFailed(val message: String) : RenderFailure

  data class ParseFailed(val reason: ParseFailureReason) : RenderFailure
}

sealed interface RenderedMessage {
  val rawText: String

  data class Rendered(
    val tier: Tier,
    val classifiedTier: Tier,
    val html: String,
    val htmlHash: String,
    val tree: RenderTree,
    override val rawText: String,
    val regexErrors: List<String> = emptyList(),
  ) : RenderedMessage

  data class Failed(
    val failure: RenderFailure,
    override val rawText: String,
  ) : RenderedMessage
}

class MessagePipeline(
  private val displayRegex: DisplayRegex = DisplayRegex.Identity,
  private val overrides: TierOverrides = TierOverrides.None,
  private val cache: TierCache = TierCache(),
  private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
  private val greetingEjs: GreetingEjsCheck = GreetingEjsCheck.None,
) {
  private val recent = RecentRenders()

  fun renderedBefore(inputs: RenderInputs): RenderedMessage? = recent.ofNow(inputs)

  suspend fun render(inputs: RenderInputs): RenderedMessage =
    render(inputs.swipe, inputs.chat).also { recent.keep(inputs, it) }

  suspend fun render(swipe: MessageSwipe, chat: Chat): RenderedMessage {
    if (swipe.isGreeting && greetingEjs.hasError(swipe.text, chat)) {
      return RenderedMessage.Failed(
        failure = RenderFailure.EjsFailed,
        rawText = swipe.text,
      )
    }
    return when (val regexResult = runDisplayRegex(swipe, chat)) {
      is DisplayRegexResult.Failed -> RenderedMessage.Failed(
        failure = RenderFailure.RegexFailed(regexResult.message),
        rawText = swipe.text,
      )
      is DisplayRegexResult.Applied -> renderParsed(swipe, chat, regexResult.text, regexResult.errors)
    }
  }

  private suspend fun renderParsed(
    swipe: MessageSwipe,
    chat: Chat,
    transformed: String,
    regexErrors: List<String>,
  ): RenderedMessage {
    val classified = withContext(dispatcher) { parseAndClassify(swipe.key, transformed) }
    return when (classified) {
      is ClassifiedHtml.Failed -> RenderedMessage.Failed(
        failure = RenderFailure.ParseFailed(classified.reason),
        rawText = swipe.text,
      )
      is ClassifiedHtml.Ready -> {
        val effectiveTier = overrides.messageOverride(swipe.messageId)
          ?: overrides.chatOverride(chat.id)
          ?: classified.tier
        RenderedMessage.Rendered(
          tier = effectiveTier,
          classifiedTier = classified.tier,
          html = classified.tree.html,
          htmlHash = classified.htmlHash,
          tree = classified.tree,
          rawText = swipe.text,
          regexErrors = regexErrors,
        )
      }
    }
  }

  private suspend fun parseAndClassify(key: SwipeKey, markdown: String): ClassifiedHtml =
    parseAndClassifyWith(markdown) { tree, htmlHash ->
      cache.getOrClassify(key, htmlHash) { TierClassifier.classify(tree) }.tier
    }

  companion object {
    fun renderStandalone(text: String): RenderedMessage =
      when (val classified = parseAndClassifyWith(text) { tree, _ -> TierClassifier.classify(tree) }) {
        is ClassifiedHtml.Failed -> RenderedMessage.Failed(RenderFailure.ParseFailed(classified.reason), rawText = text)
        is ClassifiedHtml.Ready -> RenderedMessage.Rendered(
          tier = classified.tier,
          classifiedTier = classified.tier,
          html = classified.tree.html,
          htmlHash = classified.htmlHash,
          tree = classified.tree,
          rawText = text,
        )
      }
  }

  @Suppress("TooGenericExceptionCaught")
  private suspend fun runDisplayRegex(swipe: MessageSwipe, chat: Chat): DisplayRegexResult = try {
    displayRegex.apply(swipe, chat)
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (error: Exception) {
    DisplayRegexResult.Failed(error.message ?: error::class.simpleName.orEmpty())
  }
}

private sealed interface ClassifiedHtml {
  data class Ready(val tree: RenderTree, val htmlHash: String, val tier: Tier) : ClassifiedHtml

  data class Failed(val reason: ParseFailureReason) : ClassifiedHtml
}

private inline fun parseAndClassifyWith(
  markdown: String,
  resolveTier: (RenderTree, String) -> Tier,
): ClassifiedHtml = when (val result = RenderTree.parseMarkdown(markdown)) {
  is RenderTreeResult.Failed -> ClassifiedHtml.Failed(result.reason)
  is RenderTreeResult.Parsed -> {
    val htmlHash = sha256Hex(result.tree.html)
    ClassifiedHtml.Ready(result.tree, htmlHash, resolveTier(result.tree, htmlHash))
  }
}
