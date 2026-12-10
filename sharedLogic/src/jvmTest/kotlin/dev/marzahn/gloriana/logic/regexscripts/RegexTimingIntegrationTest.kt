package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.contextlog.RewriteTarget
import dev.marzahn.gloriana.logic.contextlog.RewrittenByRegex
import dev.marzahn.gloriana.logic.generation.ReplyHarness
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoments
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.template.engine.QuickJsScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class RegexTimingIntegrationTest {
  private val generousEngine = ScriptEngine { limits ->
    val session = QuickJsScriptEngine(Dispatchers.Default).open(
      limits.copy(perCall = maxOf(limits.perCall, GENEROUS_LIMIT), perTask = maxOf(limits.perTask, 30.seconds)),
    )
    object : ScriptSession by session {
      override suspend fun regex(pattern: String, flags: String, text: String, limit: Duration) =
        session.regex(pattern, flags, text, maxOf(limit, GENEROUS_LIMIT))

      override suspend fun regexMatches(pattern: String, flags: String, text: String, limit: Duration) =
        session.regexMatches(pattern, flags, text, maxOf(limit, GENEROUS_LIMIT))
    }
  }

  private fun script(
    name: String,
    find: String,
    replace: String,
    timing: RegexTiming,
    placements: List<RegexPlacement>,
    minDepth: Int? = null,
    maxDepth: Int? = null,
  ) = RegexScript(
    id = UuidV7IdFactory.newId(),
    scriptName = name,
    findRegex = find,
    replaceString = replace,
    placement = placements.map { it.code },
    markdownOnly = timing.markdownOnly,
    promptOnly = timing.promptOnly,
    runOnEdit = timing.runOnEdit,
    minDepth = minDepth,
    maxDepth = maxDepth,
  )

  private fun allTimingsSet() = RegexSet(
    id = UuidV7IdFactory.newId(),
    name = "All timings",
    scripts = listOf(
      script("User receive", "/\\[RU\\]/g", "USER_FIXED", RegexTiming.Receive, listOf(RegexPlacement.UserInput)),
      script("Reply receive", "/\\[RA\\]/g", "AI_FIXED", RegexTiming.Receive, listOf(RegexPlacement.AiOutput)),
      script("Reason receive", "/\\[RR\\]/g", "REASON_FIXED", RegexTiming.Receive, listOf(RegexPlacement.Reasoning)),
      script("Once marker", "/ONCE/g", "ONCE_X", RegexTiming.Receive, USER_AND_AI),
      script("Display only", "/\\[D\\]/g", "DISPLAYED", RegexTiming.Display, USER_AND_AI),
      script("Send only", "/\\[S\\]/g", "SENT", RegexTiming.Send, USER_AND_AI),
      script("Send and display", "/\\[SD\\]/g", "BOTH", RegexTiming.SendAndDisplay, USER_AND_AI),
    ),
  )

  private fun editTimingsSet() = RegexSet(
    id = UuidV7IdFactory.newId(),
    name = "Edit timings",
    scripts = listOf(
      script("Receive only", "/\\[REC\\]/g", "SHOULD_NOT_RUN", RegexTiming.Receive, USER_AND_AI),
      script("Receive and edit both", "/\\[EDIT\\]/g", "EDITED_OK", RegexTiming.ReceiveAndEdit, USER_AND_AI),
      script(
        "Ai edit only",
        "/\\[AI_ONLY\\]/g",
        "AI_EDITED",
        RegexTiming.ReceiveAndEdit,
        listOf(RegexPlacement.AiOutput),
      ),
      script("Display only", "/\\[DISP\\]/g", "SHOULD_NOT_RUN", RegexTiming.Display, USER_AND_AI),
    ),
  )

  private fun macroContexts(chats: ChatLibrary) = ChatMacroContexts(
    chats = chats.repository,
    characters = CharacterLookup(chats.database.characterDao()),
    personas = chats.personas.prompts,
    moments = fixedMoments,
    variables = chats.variables,
  )

  private fun regexRepo(chats: ChatLibrary, clock: UpdatedAtClock) = RegexSetRepository(
    chats.database,
    chats.database.regexSetDao(),
    ChatLookup(chats.database.chatDao()),
    clock,
    Tombstones(chats.database, clock),
  )

  private fun attachRewriter(
    chats: ChatLibrary,
    repo: RegexSetRepository,
    engine: ScriptEngine = generousEngine,
    log: ProblemLog = ProblemLog { _, _ -> },
  ): MessageRegexRewriter = MessageRegexRewriter(
    engine = engine,
    scripts = ChatRegexScripts(repo),
    macroContexts = macroContexts(chats),
    log = log,
  ).also { rewriter ->
    chats.editTransform = rewriter
    chats.receiveTransform = rewriter
  }

  private suspend fun seedConversation(chats: ChatLibrary) =
    chats.started(chats.newChat(chats.character())).also { chat ->
    val draft = checkNotNull(
      chats.replyRows.startReply(chat.id, "Initial user", chat.characterIds.first(), AssemblyWrites.None, emptyList()),
    )
    chats.replyRows.settle(draft, ReplyText("Initial reply", ""), SwipeEnd.Complete, AssemblyWrites.None)
  }

  @Test
  fun receiveRewritesStoredSentMessageAndReplyOnceAndRecordsInContextLog(@TempDir dir: Path) = runBlocking {
    val replyApi = ModelApi { _, _ ->
      flowOf(
        ModelEvent.ReasoningDelta("Thought [RR]"),
        ModelEvent.TextDelta("Reply [RA] ONCE [D] [S] [SD]"),
        ModelEvent.Finish(FinishReason.Completed),
      )
    }
    ReplyHarness(dir, modelApi = { replyApi }).use { harness ->
      val chat = harness.chat()
      val set = allTimingsSet()
      harness.regexSetRepository.save(set)
      assertTrue(harness.regexSetRepository.attachToChat(chat.id, set.id))

      harness.sent(chat.id, "User [RU] ONCE [D] [S] [SD]")
      assertNull(harness.settled(chat.id))

      val messages = harness.library.repository.messages(chat.id).first()
      assertEquals("User USER_FIXED ONCE_X [D] [S] [SD]", messages[1].shown.text)
      assertEquals("Reply AI_FIXED ONCE_X [D] [S] [SD]", messages[2].shown.text)
      assertEquals("Thought REASON_FIXED", messages[2].shown.reasoning)

      val log = checkNotNull(harness.library.contextLogs.log(harness.newestLogId(chat.id)).first())
      assertEquals(
        listOf(
          RewrittenByRegex(RewriteTarget.UserMessage, "User receive"),
          RewrittenByRegex(RewriteTarget.UserMessage, "Once marker"),
          RewrittenByRegex(RewriteTarget.Reply, "Reply receive"),
          RewrittenByRegex(RewriteTarget.Reply, "Once marker"),
          RewrittenByRegex(RewriteTarget.Reasoning, "Reason receive"),
        ),
        log.rewrittenByRegexScripts,
      )
      assertTrue(log.sections.none { "[RU]" in it.text })

      val chatScripts = ChatRegexScripts(harness.regexSetRepository)
      DisplayRegexRunner(
        chatScripts,
        generousEngine,
        harness.library.repository,
        macroContexts(harness.library),
      ).use { display ->
        val shownReply = display.apply(messages[2].id, 0, messages[2].shown.text, display.prepareChat(chat))
        assertEquals("Reply AI_FIXED ONCE_X DISPLAYED [S] BOTH", shownReply.text)
        assertFalse("ONCE_X_X" in shownReply.text)
      }
    }
  }

  @Test
  fun receiveAndEditRunsAgainOnSavedEditWhileReceiveDoesNot(@TempDir dir: Path) = runBlocking {
    ChatLibrary(dir).use { chats ->
      val repo = regexRepo(chats, UpdatedAtClock())
      attachRewriter(chats, repo)
      val chat = seedConversation(chats)

      val set = editTimingsSet()
      repo.save(set)
      assertTrue(repo.attachToChat(chat.id, set.id))

      val messages = chats.repository.messages(chat.id).first()
      assertEquals(
        MessageActionResult.Done,
        chats.messageActions.editMessage(messages[1].id, "User [REC] [EDIT] [AI_ONLY] [DISP]"),
      )
      assertEquals(
        MessageActionResult.Done,
        chats.messageActions.editMessage(messages[2].id, "Reply [REC] [EDIT] [AI_ONLY] [DISP]"),
      )

      val updated = chats.repository.messages(chat.id).first()
      assertEquals("User [REC] EDITED_OK [AI_ONLY] [DISP]", updated[1].shown.text)
      assertEquals("Reply [REC] EDITED_OK AI_EDITED [DISP]", updated[2].shown.text)
    }
  }

  @Test
  fun continueRewritesJoinedReplyRatherThanFragment(@TempDir dir: Path) = runBlocking {
    var turn = 0
    val replyApi = ModelApi { _, _ ->
      val text = if (turn++ == 0) "Hello" else " world"
      flowOf(ModelEvent.TextDelta(text), ModelEvent.Finish(FinishReason.Completed))
    }
    ReplyHarness(dir, modelApi = { replyApi }).use { harness ->
      val chat = harness.chat()
      val set = RegexSet(
        id = UuidV7IdFactory.newId(),
        name = "Continue receive",
        scripts = listOf(
          script("Trim leading", "/^\\s+/", "", RegexTiming.Receive, listOf(RegexPlacement.AiOutput)),
          script("Join phrase", "/Hello world/", "Hi there", RegexTiming.Receive, listOf(RegexPlacement.AiOutput)),
        ),
      )
      harness.regexSetRepository.save(set)
      assertTrue(harness.regexSetRepository.attachToChat(chat.id, set.id))

      val replyId = harness.sent(chat.id, "Go")
      assertNull(harness.settled(chat.id))
      assertEquals("Hello", harness.library.repository.messages(chat.id).first()[2].shown.text)

      harness.writer.continueMessage(chat.id, replyId)
      assertNull(harness.settled(chat.id))
      assertEquals("Hi there", harness.library.repository.messages(chat.id).first()[2].shown.text)
    }
  }

  @Test
  fun continueDoesNotReapplyNonIdempotentReceiveScriptToStoredPrefix(@TempDir dir: Path) = runBlocking {
    var turn = 0
    val replyApi = ModelApi { _, _ ->
      val text = if (turn++ == 0) "a" else "ba"
      flowOf(ModelEvent.TextDelta(text), ModelEvent.Finish(FinishReason.Completed))
    }
    ReplyHarness(dir, modelApi = { replyApi }).use { harness ->
      val chat = harness.chat()
      val set = RegexSet(
        id = UuidV7IdFactory.newId(),
        name = "Non-idempotent receive",
        scripts = listOf(
          script("Double a", "/a/g", "aa", RegexTiming.Receive, listOf(RegexPlacement.AiOutput)),
        ),
      )
      harness.regexSetRepository.save(set)
      assertTrue(harness.regexSetRepository.attachToChat(chat.id, set.id))

      val replyId = harness.sent(chat.id, "Go")
      assertNull(harness.settled(chat.id))
      assertEquals("aa", harness.library.repository.messages(chat.id).first()[2].shown.text)

      harness.writer.continueMessage(chat.id, replyId)
      assertNull(harness.settled(chat.id))
      assertEquals("aa baa", harness.library.repository.messages(chat.id).first()[2].shown.text)
    }
  }

  @Test
  fun continueHandlesChainedScriptsLookbehindAndStraddlingMatch(@TempDir dir: Path) = runBlocking {
    var turn = 0
    val replyApi = ModelApi { _, _ ->
      val text = if (turn++ == 0) "Hello" else "cat"
      flowOf(ModelEvent.TextDelta(text), ModelEvent.Finish(FinishReason.Completed))
    }
    ReplyHarness(dir, modelApi = { replyApi }).use { harness ->
      val chat = harness.chat()
      val set = RegexSet(
        id = UuidV7IdFactory.newId(),
        name = "Continue chained and boundary",
        scripts = listOf(
          script("Step 1", "/cat/g", "dog", RegexTiming.Receive, listOf(RegexPlacement.AiOutput)),
          script("Step 2", "/dog/g", "wolf", RegexTiming.Receive, listOf(RegexPlacement.AiOutput)),
          script("Lookbehind", "/(?<=Hello) wolf/", " friend", RegexTiming.Receive, listOf(RegexPlacement.AiOutput)),
          script("Straddle", "/lo fri/", "LO_FRI", RegexTiming.Receive, listOf(RegexPlacement.AiOutput)),
        ),
      )
      harness.regexSetRepository.save(set)
      assertTrue(harness.regexSetRepository.attachToChat(chat.id, set.id))

      val replyId = harness.sent(chat.id, "Go")
      assertNull(harness.settled(chat.id))
      assertEquals("Hello", harness.library.repository.messages(chat.id).first()[2].shown.text)

      harness.writer.continueMessage(chat.id, replyId)
      assertNull(harness.settled(chat.id))
      assertEquals("HelLO_FRIend", harness.library.repository.messages(chat.id).first()[2].shown.text)
    }
  }

  @Test
  fun continueSkipsNonGlobalMatchContainedInStoredPrefix(@TempDir dir: Path) = runBlocking {
    var turn = 0
    val replyApi = ModelApi { _, _ ->
      val text = if (turn++ == 0) "bb" else "b"
      flowOf(ModelEvent.TextDelta(text), ModelEvent.Finish(FinishReason.Completed))
    }
    ReplyHarness(dir, modelApi = { replyApi }).use { harness ->
      val chat = harness.chat()
      val set = RegexSet(
        id = UuidV7IdFactory.newId(),
        name = "Non-global prefix",
        scripts = listOf(
          script("Non-global b", "/b/", "B", RegexTiming.Receive, listOf(RegexPlacement.AiOutput)),
        ),
      )
      harness.regexSetRepository.save(set)
      assertTrue(harness.regexSetRepository.attachToChat(chat.id, set.id))

      val replyId = harness.sent(chat.id, "Go")
      assertNull(harness.settled(chat.id))
      assertEquals("Bb", harness.library.repository.messages(chat.id).first()[2].shown.text)

      harness.writer.continueMessage(chat.id, replyId)
      assertNull(harness.settled(chat.id))
      assertEquals("Bb b", harness.library.repository.messages(chat.id).first()[2].shown.text)
    }
  }

  @Test
  fun swipeWithReceiveScriptRewritesNewSwipe(@TempDir dir: Path) = runBlocking {
    var turn = 0
    val replyApi = ModelApi { _, _ ->
      val text = if (turn++ == 0) "First [TAG]" else "Second [TAG]"
      flowOf(ModelEvent.TextDelta(text), ModelEvent.Finish(FinishReason.Completed))
    }
    ReplyHarness(dir, modelApi = { replyApi }).use { harness ->
      val chat = harness.chat()
      val set = RegexSet(
        id = UuidV7IdFactory.newId(),
        name = "Swipe receive",
        scripts = listOf(
          script("", "/\\[TAG\\]/g", "FIXED", RegexTiming.Receive, listOf(RegexPlacement.AiOutput)),
        ),
      )
      harness.regexSetRepository.save(set)
      assertTrue(harness.regexSetRepository.attachToChat(chat.id, set.id))

      val replyId = harness.sent(chat.id, "Go")
      assertNull(harness.settled(chat.id))
      assertEquals("First FIXED", harness.library.repository.messages(chat.id).first()[2].shown.text)

      harness.writer.swipe(chat.id, replyId)
      assertNull(harness.settled(chat.id))
      assertEquals("Second FIXED", harness.library.repository.messages(chat.id).first()[2].shown.text)

      val log = checkNotNull(harness.library.contextLogs.log(harness.newestLogId(chat.id)).first())
      assertEquals(listOf(RewrittenByRegex(RewriteTarget.Reply, UNNAMED_REGEX_SCRIPT)), log.rewrittenByRegexScripts)
    }
  }

  @Test
  fun leftoverDraftRunsReceiveScriptsWhenSettledAtStart(@TempDir dir: Path) = runBlocking {
    ReplyHarness(dir).use { harness ->
      val chat = harness.chat()
      val set = RegexSet(
        id = UuidV7IdFactory.newId(),
        name = "Leftover receive",
        scripts = listOf(
          script("Leftover fix", "/\\[RAW\\]/g", "REWRITTEN", RegexTiming.Receive, listOf(RegexPlacement.AiOutput)),
        ),
      )
      harness.regexSetRepository.save(set)
      assertTrue(harness.regexSetRepository.attachToChat(chat.id, set.id))

      val draft = checkNotNull(
        harness.library.replyRows.startReply(
          chat.id,
          "Hello",
          chat.characterIds.first(),
          AssemblyWrites.None,
          emptyList(),
        ),
      )
      harness.library.replyRows.save(draft, ReplyText("Partial [RAW]", ""))
      assertTrue(harness.library.leftoverDrafts.keepAsUnfinished())

      val messages = harness.library.repository.messages(chat.id).first()
      assertEquals("Partial REWRITTEN", messages[2].shown.text)
    }
  }

  @Test
  fun failingReceiveAndEditScriptLeavesTextUnchangedAndRecordsError(@TempDir dir: Path) = runBlocking {
    ChatLibrary(dir).use { chats ->
      val repo = regexRepo(chats, UpdatedAtClock())
      attachRewriter(chats, repo)
      val chat = seedConversation(chats)

      val broken = script("Broken edit", "/[unclosed/g", "NOPE", RegexTiming.ReceiveAndEdit, USER_AND_AI)
      val set = RegexSet(UuidV7IdFactory.newId(), "Broken", listOf(broken))
      repo.save(set)
      assertTrue(repo.attachToChat(chat.id, set.id))

      val replyId = chats.repository.messages(chat.id).first()[2].id
      assertEquals(MessageActionResult.Done, chats.messageActions.editMessage(replyId, "Kept as written"))
      assertEquals("Kept as written", chats.repository.messages(chat.id).first()[2].shown.text)

      val recorded = chats.regexErrors.errorsFor(replyId).first()
      assertEquals(listOf("Broken edit"), recorded.map { it.scriptName })

      repo.save(set.copy(scripts = emptyList()))
      assertEquals(MessageActionResult.Done, chats.messageActions.editMessage(replyId, "Clean edit"))
      assertEquals(emptyList(), chats.regexErrors.errorsFor(replyId).first())
    }
  }

  @Test
  fun failingReceiveAndThrowingEngineKeepSavedReplyAndEdit(@TempDir dir: Path) = runBlocking {
    val replyApi = ModelApi { _, _ ->
      flowOf(ModelEvent.TextDelta("Raw reply"), ModelEvent.Finish(FinishReason.Completed))
    }
    ReplyHarness(dir, modelApi = { replyApi }).use { harness ->
      val chat = harness.chat()
      val set = RegexSet(
        id = UuidV7IdFactory.newId(),
        name = "Broken receive",
        scripts = listOf(
          script("Broken receive", "/[unclosed/g", "NOPE", RegexTiming.Receive, USER_AND_AI),
        ),
      )
      harness.regexSetRepository.save(set)
      assertTrue(harness.regexSetRepository.attachToChat(chat.id, set.id))

      val replyId = harness.sent(chat.id, "Raw user")
      assertNull(harness.settled(chat.id))

      val messages = harness.library.repository.messages(chat.id).first()
      assertEquals("Raw user", messages[1].shown.text)
      assertEquals("Raw reply", messages[2].shown.text)
      assertEquals(
        listOf("Broken receive"),
        harness.library.regexErrors.errorsFor(messages[1].id).first().map { it.scriptName },
      )
      assertEquals(
        listOf("Broken receive"),
        harness.library.regexErrors.errorsFor(replyId).first().map { it.scriptName },
      )

      val log = checkNotNull(harness.library.contextLogs.log(harness.newestLogId(chat.id)).first())
      assertEquals(listOf("Broken receive", "Broken receive"), log.failedRegexScripts.map { it.scriptName })

      val throwingEngine = ScriptEngine { error("engine unavailable") }
      attachRewriter(harness.library, harness.regexSetRepository, engine = throwingEngine)
      val editSet = RegexSet(
        id = UuidV7IdFactory.newId(),
        name = "Throwing edit",
        scripts = listOf(script("Edit rule", "/raw/g", "X", RegexTiming.ReceiveAndEdit, USER_AND_AI)),
      )
      harness.regexSetRepository.save(editSet)
      assertTrue(harness.regexSetRepository.attachToChat(chat.id, editSet.id))

      assertEquals(MessageActionResult.Done, harness.library.messageActions.editMessage(replyId, "still raw"))
      assertEquals("still raw", harness.library.repository.messages(chat.id).first()[2].shown.text)
      assertTrue(harness.library.regexErrors.errorsFor(replyId).first().isNotEmpty())
    }
  }

  @Test
  fun receiveAndEditRespectsMinAndMaxDepthOnSavedEdit(@TempDir dir: Path) = runBlocking {
    ChatLibrary(dir).use { chats ->
      val repo = regexRepo(chats, UpdatedAtClock())
      attachRewriter(chats, repo)
      val chat = seedConversation(chats)

      val set = RegexSet(
        id = UuidV7IdFactory.newId(),
        name = "Depth edit",
        scripts = listOf(
          script(
            "Depth 1 only",
            "/\\[D\\]/g",
            "REWRITTEN",
            RegexTiming.ReceiveAndEdit,
            USER_AND_AI,
            minDepth = 1,
            maxDepth = 1,
          ),
        ),
      )
      repo.save(set)
      assertTrue(repo.attachToChat(chat.id, set.id))

      val messages = chats.repository.messages(chat.id).first()
      assertEquals(MessageActionResult.Done, chats.messageActions.editMessage(messages[1].id, "At depth 1 [D]"))
      assertEquals(MessageActionResult.Done, chats.messageActions.editMessage(messages[2].id, "At depth 0 [D]"))

      val updated = chats.repository.messages(chat.id).first()
      assertEquals("At depth 1 REWRITTEN", updated[1].shown.text)
      assertEquals("At depth 0 [D]", updated[2].shown.text)
    }
  }

  @Test
  fun failingReceiveOnReplyAndContinueKeepRawTextAndRecordError(@TempDir dir: Path) = runBlocking {
    var turn = 0
    val replyApi = ModelApi { _, _ ->
      val text = if (turn++ == 0) "Raw first" else " raw second"
      flowOf(ModelEvent.TextDelta(text), ModelEvent.Finish(FinishReason.Completed))
    }
    ReplyHarness(dir, modelApi = { replyApi }).use { harness ->
      val chat = harness.chat()
      val throwingEngine = ScriptEngine { error("quickjs crashed") }
      attachRewriter(harness.library, harness.regexSetRepository, engine = throwingEngine)
      val set = RegexSet(
        id = UuidV7IdFactory.newId(),
        name = "Reply throw",
        scripts = listOf(script("Reply rule", "/Raw/g", "X", RegexTiming.Receive, listOf(RegexPlacement.AiOutput))),
      )
      harness.regexSetRepository.save(set)
      assertTrue(harness.regexSetRepository.attachToChat(chat.id, set.id))

      val replyId = harness.sent(chat.id, "Go")
      assertNull(harness.settled(chat.id))
      assertEquals("Raw first", harness.library.repository.messages(chat.id).first()[2].shown.text)
      assertTrue(harness.library.regexErrors.errorsFor(replyId).first().isNotEmpty())
      val firstLog = checkNotNull(harness.library.contextLogs.log(harness.newestLogId(chat.id)).first())
      assertTrue(firstLog.failedRegexScripts.isNotEmpty())

      harness.writer.continueMessage(chat.id, replyId)
      assertNull(harness.settled(chat.id))
      assertEquals("Raw first raw second", harness.library.repository.messages(chat.id).first()[2].shown.text)
      assertTrue(harness.library.regexErrors.errorsFor(replyId).first().isNotEmpty())
      val secondLog = checkNotNull(harness.library.contextLogs.log(harness.newestLogId(chat.id)).first())
      assertTrue(secondLog.failedRegexScripts.isNotEmpty())
    }
  }

  private companion object {
    val GENEROUS_LIMIT = 5.seconds
    val USER_AND_AI = listOf(RegexPlacement.UserInput, RegexPlacement.AiOutput)
  }
}
