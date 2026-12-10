package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

class DisplayChatSnapshot internal constructor(
  internal val scripts: List<RegexScript>,
  internal val placements: Map<Uuid, RegexPlacement>,
  internal val depths: Map<Uuid, Int>,
  internal val macros: ChatMacroSnapshot,
)

class DisplayRegexRunner internal constructor(
  private val scripts: ChatRegexScripts,
  private val engine: ScriptEngine,
  private val chats: ChatRepository,
  private val macroContexts: ChatMacroContexts,
  private val cacheCapacity: Int = DEFAULT_CACHE_CAPACITY,
) : AutoCloseable {
  private val cacheLock = Mutex()
  private val cache = LinkedHashMap<DisplayCacheKey, RegexRunResult>()
  private val sessionLock = Mutex()
  private var reusableSession: ScriptSession? = null

  suspend fun prepareChat(chat: Chat): DisplayChatSnapshot {
    val messages = chats.messages(chat.id).first()
    return DisplayChatSnapshot(
      scripts = scripts.forChat(chat.id),
      placements = messages.associate { it.id to it.role.regexPlacement() },
      depths = visibleMessageDepths(messages),
      macros = macroContexts.snapshot(chat.id, chat),
    )
  }

  suspend fun apply(
    messageId: Uuid,
    swipeIndex: Int,
    text: String,
    snapshot: DisplayChatSnapshot,
    placement: RegexPlacement = snapshot.placements[messageId] ?: RegexPlacement.AiOutput,
    depth: Int? = snapshot.depths[messageId],
  ): RegexRunResult =
    if (text.isEmpty()) {
      RegexRunResult(text)
    } else {
      val applicable = snapshot.scripts.filter {
        RegexScriptRunner.appliesTo(it, placement, RegexRunMode.Display, depth)
      }
      if (applicable.isEmpty()) {
        RegexRunResult(text)
      } else {
        runOrCached(messageId, swipeIndex, text, placement, depth, applicable, snapshot.macros)
      }
    }

  override fun close() {
    reusableSession?.close()
    reusableSession = null
  }

  private suspend fun runOrCached(
    messageId: Uuid,
    swipeIndex: Int,
    text: String,
    placement: RegexPlacement,
    depth: Int?,
    applicable: List<RegexScript>,
    macros: ChatMacroSnapshot,
  ): RegexRunResult {
    val cacheKey = DisplayCacheKey(
      messageId = messageId,
      swipeIndex = swipeIndex,
      placement = placement,
      textHash = text.hashCode(),
      textLength = text.length,
      scriptsVersion = scriptsFingerprint(applicable),
      macrosVersion = macros.fingerprint,
    )
    cacheLock.withLock {
      cache.remove(cacheKey)?.let { cached ->
        cache[cacheKey] = cached
        return cached
      }
    }
    val result = sessionLock.withLock {
      val session = reusableSession ?: engine.open(RegexScriptRunner.sessionLimits).also { reusableSession = it }
      val run = RegexScriptRunner.runAll(
        scripts = applicable,
        rawText = text,
        placement = placement,
        mode = RegexRunMode.Display,
        macros = macros.context,
        matcher = session::regexMatches,
        depth = depth,
      )
      if (run.errors.any { it.reason !is RegexFailureReason.InvalidPattern }) {
        reusableSession?.close()
        reusableSession = null
      }
      run
    }
    cacheLock.withLock {
      if (cache.size >= cacheCapacity && cacheKey !in cache) {
        cache.keys.firstOrNull()?.let(cache::remove)
      }
      cache[cacheKey] = result
    }
    return result
  }

  private fun scriptsFingerprint(scripts: List<RegexScript>): Int = scripts.map { script ->
    listOf(
      script.id,
      script.findRegex,
      script.replaceString,
      script.trimStrings,
      script.placement,
      script.disabled,
      script.markdownOnly,
      script.promptOnly,
      script.substituteRegex,
      script.minDepth,
      script.maxDepth,
    )
  }.hashCode()

  private companion object {
    const val DEFAULT_CACHE_CAPACITY = 512
  }
}

private data class DisplayCacheKey(
  val messageId: Uuid,
  val swipeIndex: Int,
  val placement: RegexPlacement,
  val textHash: Int,
  val textLength: Int,
  val scriptsVersion: Int,
  val macrosVersion: Int,
)
