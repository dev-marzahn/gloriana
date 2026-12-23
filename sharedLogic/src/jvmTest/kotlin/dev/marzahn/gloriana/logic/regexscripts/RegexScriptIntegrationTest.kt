package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.connection.ConnectionLibrary
import dev.marzahn.gloriana.logic.connection.draft
import dev.marzahn.gloriana.logic.connection.api.FinishReason
import dev.marzahn.gloriana.logic.connection.api.ModelApi
import dev.marzahn.gloriana.logic.connection.api.ModelEvent
import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.contextlog.SentRequest
import dev.marzahn.gloriana.logic.contextlog.logged
import dev.marzahn.gloriana.logic.debug.RenderingFixtures
import dev.marzahn.gloriana.logic.generation.ReplyCollector
import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookScope
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.prompt.PromptAsk
import dev.marzahn.gloriana.logic.prompt.PromptAssembly
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.prompt.lengthCounter
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoment
import dev.marzahn.gloriana.logic.prompt.target
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.connection.ConnectionPick
import dev.marzahn.gloriana.logic.summary.SummaryReply
import dev.marzahn.gloriana.logic.summary.SummaryRequester
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.WindowTokenCounter
import dev.marzahn.gloriana.logic.template.ejs.EjsRenderer
import dev.marzahn.gloriana.logic.template.ejs.ResourceEjsLibrary
import dev.marzahn.gloriana.logic.template.engine.QuickJsScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptSession
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

class RegexScriptIntegrationTest {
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

  private val generousEjs = EjsRenderer(generousEngine, ResourceEjsLibrary)

  private fun basicPreset() = PresetContent(
    rows = listOf(
      PresetEntry(
        id = Uuid.random(),
        identifier = "worldInfoBefore",
        name = "worldInfoBefore",
        text = "",
        filledByApp = true,
        enabled = true,
        role = PromptRole.System,
        placement = EntryPlacement.Relative,
      ),
      PresetEntry(
        id = Uuid.random(),
        identifier = "chatHistory",
        name = "chatHistory",
        text = "",
        filledByApp = true,
        enabled = true,
        role = PromptRole.System,
        placement = EntryPlacement.Relative,
      ),
    ),
    wrappers = WrapperPrompts.Defaults,
    continuePostfix = ContinuePostfix.Default,
  )

  private fun message(role: MessageRole, text: String, position: Long) = ChatMessage(
    id = UuidV7IdFactory.newId(),
    position = position,
    role = role,
    speakingCharacterId = null,
    hidden = false,
    shown = Swipe(id = UuidV7IdFactory.newId(), index = 0, text = text, reasoning = "", end = SwipeEnd.Complete),
    swipeCount = 1,
    failedNewSwipe = null,
  )

  private fun promptScript(
    name: String,
    find: String,
    replace: String,
    placement: RegexPlacement,
    markdownOnly: Boolean = false,
    disabled: Boolean = false,
  ) = RegexScript(
    id = UuidV7IdFactory.newId(),
    scriptName = name,
    findRegex = find,
    replaceString = replace,
    placement = listOf(placement.code),
    disabled = disabled,
    markdownOnly = markdownOnly,
    promptOnly = !markdownOnly,
  )

  private fun worldLorebook() = AppliedLorebook(
    lorebook = Lorebook(
      id = UuidV7IdFactory.newId(),
      name = "World",
      global = true,
      entries = listOf(
        LorebookEntry(
          id = UuidV7IdFactory.newId(),
          fields = LorebookEntryFields(keys = listOf("lantern"), content = "Lore [L]", constant = true),
        ),
      ),
    ),
    scope = LorebookScope.Global,
  )

  private fun promptSource(
    scripts: List<RegexScript>,
    lorebooks: List<AppliedLorebook> = emptyList(),
    cast: ChatCast = ChatCast.Empty,
  ) = PromptSource(
    character = CharacterFields(name = "Aria"),
    characterPronouns = Pronouns.None,
    persona = PersonaInPrompt(name = "You", description = "", pronouns = Pronouns.None),
    preset = basicPreset(),
    lorebooks = lorebooks,
    cast = cast,
    regexScripts = scripts,
  )

  @Test
  fun promptAssemblyRunsPromptScopedScriptsAndRecordsErrorsInContextLog() = runBlocking {
    val scripts = listOf(
      promptScript("User tag", "/\\[U\\]/g", "USER_TAG", RegexPlacement.UserInput),
      promptScript("AI tag", "/\\[A\\]/g", "AI_TAG", RegexPlacement.AiOutput),
      promptScript("Lore tag", "/\\[L\\]/g", "LORE_TAG", RegexPlacement.WorldInfo),
      promptScript(
        "Display only",
        "/AI_TAG/g",
        "SHOULD_NOT_RUN_IN_PROMPT",
        RegexPlacement.AiOutput,
        markdownOnly = true,
      ),
      promptScript("Broken", "/[unclosed/g", "NOPE", RegexPlacement.AiOutput),
    )
    val source = promptSource(scripts, lorebooks = listOf(worldLorebook()))
    val messages = listOf(
      message(MessageRole.Character, "Hello [A]", position = 0),
      message(MessageRole.User, "Hi [U]", position = 1),
    )
    val target = target(contextTokens = Int.MAX_VALUE)
    val assembled = PromptAssembly(lengthCounter(), generousEjs).assemble(
      source,
      messages,
      PromptAsk.NextReply,
      fixedMoment,
      UuidV7IdFactory.newId(),
      target,
      Variables.None,
    )

    val texts = assembled.promptSections.map { it.text }
    assertTrue(texts.any { "LORE_TAG" in it })
    assertTrue(texts.any { it == "Hello AI_TAG" } && texts.any { it == "Hi USER_TAG" })
    assertTrue(texts.none { "SHOULD_NOT_RUN_IN_PROMPT" in it })
    assertEquals(1, assembled.regexErrors.size)
    assertIs<RegexFailureReason.InvalidPattern>(assembled.regexErrors.single().reason)

    val logged = SentRequest(
      UuidV7IdFactory.newId(),
      RequestKind.Reply,
      Instant.fromEpochMilliseconds(0),
      target.connection,
      "Default",
      source,
      null,
      assembled,
    ).logged(UuidV7IdFactory.newId())
    assertEquals(listOf("Broken"), logged.failedRegexScripts.map { it.scriptName })
    assertTrue("AI tag" in logged.used.regexScripts)
  }

  private fun summaryRequester(
    chats: ChatLibrary,
    connections: ConnectionLibrary,
    chatScripts: ChatRegexScripts,
    engine: ScriptEngine,
    macroContexts: ChatMacroContexts,
    clock: UpdatedAtClock,
    captured: MutableList<PromptSection>,
  ): SummaryRequester {
    val stubApi = ModelApi { sections, _ ->
      captured += sections
      flowOf(ModelEvent.TextDelta("Summary text"), ModelEvent.Finish(FinishReason.Completed))
    }
    val counter = lengthCounter()
    return SummaryRequester(
      characters = chats.characters.lookup,
      personas = chats.personas.prompts,
      connections = connections.repository,
      tokenFactors = connections.tokenFactors,
      collector = ReplyCollector(stubApi, connections.tokenFactors, ProblemLog { _, _ -> }),
      tokens = counter,
      windowTokens = WindowTokenCounter(connections.repository, connections.tokenFactors, counter),
      contextLogs = chats.contextLogs,
      transform = SummarisationRegexTransform(chatScripts, engine, macroContexts, ProblemLog { _, _ -> }),
      moments = MacroMoments { fixedMoment },
      variables = chats.variables,
      problems = ProblemLog { _, _ -> },
      clock = clock,
    )
  }

  private fun regexRepo(chats: ChatLibrary, clock: UpdatedAtClock) = RegexSetRepository(
    chats.database,
    chats.database.regexSetDao(),
    ChatLookup(chats.database.chatDao()),
    clock,
    Tombstones(chats.database, clock),
  )

  private fun macroContexts(chats: ChatLibrary) = ChatMacroContexts(
    chats.repository,
    chats.characters.lookup,
    chats.personas.prompts,
    MacroMoments { fixedMoment },
    chats.variables,
  )

  @Test
  fun onlyEnabledReplacementsOfAttachedSetsRunOnDisplayAndPrompt(@TempDir dir: Path) = runBlocking {
    val attachedSet = RegexSet(
      id = UuidV7IdFactory.newId(),
      name = "Display and prompt",
      scripts = listOf(
        promptScript("Display on", "/\\[D\\]/g", "DISPLAY_ON", RegexPlacement.AiOutput, markdownOnly = true),
        promptScript("Display off", "/\\[D_OFF\\]/g", "SHOULD_NOT_RUN", RegexPlacement.AiOutput, true, disabled = true),
        promptScript("Prompt on", "/\\[P\\]/g", "PROMPT_ON", RegexPlacement.AiOutput, markdownOnly = false),
        promptScript("Prompt off", "/\\[P_OFF\\]/g", "SHOULD_NOT_RUN", RegexPlacement.AiOutput, false, disabled = true),
        RegexScript(
          id = UuidV7IdFactory.newId(),
          scriptName = "Summary only",
          findRegex = "/\\[S\\]/g",
          replaceString = "SUMMARY_ONLY",
          summarisationOnly = true,
        ),
      ),
    )
    val unattachedSet = RegexSet(
      id = UuidV7IdFactory.newId(),
      name = "Not attached",
      scripts = listOf(promptScript("Unattached", "/\\[U\\]/g", "UNATTACHED", RegexPlacement.AiOutput, true)),
    )

    ChatLibrary(dir).use { chats ->
      val repo = regexRepo(chats, UpdatedAtClock())
      repo.save(attachedSet)
      repo.save(unattachedSet)
      val chatScripts = ChatRegexScripts(repo)
      val character = chats.character()
      val attachedChat = chats.started(chats.newChat(character))
      val freshChat = chats.started(chats.newChat(character))
      assertTrue(chatScripts.forChat(freshChat.id).isEmpty())
      assertTrue(repo.attachToChat(attachedChat.id, attachedSet.id))

      val sample = "Line [D] [D_OFF] [P] [P_OFF] [U] [S]"
      val assembled = PromptAssembly(lengthCounter(), generousEjs).assemble(
        promptSource(
          chatScripts.forChat(attachedChat.id),
          cast = ChatCast.of(attachedChat.characterIds.toSet(), emptySet()),
        ),
        listOf(message(MessageRole.Character, sample, position = 0)),
        PromptAsk.NextReply,
        fixedMoment,
        attachedChat.id,
        target(contextTokens = Int.MAX_VALUE),
        Variables.None,
      )
      val promptTexts = assembled.promptSections.map { it.text }
      assertTrue(promptTexts.any { "PROMPT_ON" in it })
      assertTrue(promptTexts.none { "DISPLAY_ON" in it || "SHOULD_NOT_RUN" in it })
      assertTrue(promptTexts.none { "UNATTACHED" in it || "SUMMARY_ONLY" in it })

      DisplayRegexRunner(chatScripts, generousEngine, chats.repository, macroContexts(chats)).use { runner ->
        val displayed = runner.apply(UuidV7IdFactory.newId(), 0, sample, runner.prepareChat(attachedChat))
        assertTrue("DISPLAY_ON" in displayed.text)
        assertFalse("PROMPT_ON" in displayed.text || "SHOULD_NOT_RUN" in displayed.text)
        assertFalse("UNATTACHED" in displayed.text || "SUMMARY_ONLY" in displayed.text)
        assertEquals(sample, runner.apply(UuidV7IdFactory.newId(), 0, sample, runner.prepareChat(freshChat)).text)
      }
    }
  }

  @Test
  fun onlyEnabledSummarisationReplacementsOfAttachedSetsRunOnSummarisation(@TempDir dir: Path) = runBlocking {
    val fixture = RenderingFixtures.byName("summarisation-regex")
    val summaryEnabled = checkNotNull(
      RegexScriptJson.fromJsonObject(fixture.regexScripts.single().script, UuidV7IdFactory.newId()),
    ).copy(summarisationOnly = true)
    val summaryDisabled = summaryEnabled.copy(
      id = UuidV7IdFactory.newId(),
      scriptName = "Disabled summary",
      findRegex = "/lantern/g",
      replaceString = "DISABLED-SUMMARY",
      disabled = true,
    )
    val unattachedSummary = RegexScript(
      id = UuidV7IdFactory.newId(),
      scriptName = "Unattached summary",
      findRegex = "/watch/g",
      replaceString = "UNATTACHED_SUMMARY",
      summarisationOnly = true,
    )
    val marker = checkNotNull(fixture.marker)

    ChatLibrary(dir).use { chats ->
      ConnectionLibrary(dir, database = chats.database).use { connections ->
        val clock = UpdatedAtClock()
        val repo = regexRepo(chats, clock)
        val summarySet = RegexSet(UuidV7IdFactory.newId(), "Summary", listOf(summaryEnabled, summaryDisabled))
        val unattachedSet = RegexSet(UuidV7IdFactory.newId(), "Unattached", listOf(unattachedSummary))
        repo.save(summarySet)
        repo.save(unattachedSet)

        val chatScripts = ChatRegexScripts(repo)
        val character = chats.character()
        val attachedChat = chats.started(chats.newChat(character))
        val freshChat = chats.started(chats.newChat(character))
        val connection = connections.created(draft())
        assertTrue(chatScripts.forSummarisation(freshChat.id).isEmpty())
        assertTrue(repo.attachToChat(attachedChat.id, summarySet.id))

        val sample = "We log every lantern watch. [SUMMARISE-NOTE]"
        val attachedCaptured =
          captureSummarySections(chats, connections, chatScripts, clock, connection.id, attachedChat, sample)
        assertTrue(attachedCaptured.any { marker in it.text })
        assertTrue(attachedCaptured.none { "[SUMMARISE-NOTE]" in it.text })
        assertTrue(attachedCaptured.none { "DISABLED-SUMMARY" in it.text || "UNATTACHED_SUMMARY" in it.text })
        val summaryLogId = chats.contextLogs.logs(attachedChat.id).first().first().id
        assertEquals(
          listOf(summaryEnabled.scriptName),
          checkNotNull(chats.contextLogs.log(summaryLogId).first()).used.regexScripts,
        )

        val freshCaptured =
          captureSummarySections(chats, connections, chatScripts, clock, connection.id, freshChat, sample)
        assertTrue(freshCaptured.none { marker in it.text } && freshCaptured.any { "[SUMMARISE-NOTE]" in it.text })
      }
    }
  }

  @Test
  fun aFailedSummarisationScriptIsLoggedInFixedWordsAndShownInFull(@TempDir dir: Path) = runBlocking {
    val script = RegexScript(
      id = UuidV7IdFactory.newId(),
      scriptName = "marker-name",
      findRegex = "/(marker-pattern/g",
      replaceString = "",
      summarisationOnly = true,
    )

    ChatLibrary(dir).use { chats ->
      val repo = regexRepo(chats, UpdatedAtClock())
      val set = RegexSet(UuidV7IdFactory.newId(), "Broken", listOf(script))
      repo.save(set)
      val chat = chats.started(chats.newChat(chats.character()))
      assertTrue(repo.attachToChat(chat.id, set.id))
      val entries = mutableListOf<String>()
      val log = ProblemLog { message, cause -> entries += "$message\n${cause.stackTraceToString()}" }
      val transform = SummarisationRegexTransform(ChatRegexScripts(repo), generousEngine, macroContexts(chats), log)

      val shown = transform.transform("We log every watch.", chat.id).failedRegexScripts.single()

      assertEquals("marker-name", shown.scriptName)
      assertTrue(shown.message.startsWith("marker-name: SyntaxError"), shown.message)
      val entry = entries.single()
      assertTrue(entry.startsWith("A summarisation regex script failed: Invalid regular expression\n"), entry)
      assertFalse("marker-" in entry || "SyntaxError" in entry, entry)
    }
  }

  private suspend fun captureSummarySections(
    chats: ChatLibrary,
    connections: ConnectionLibrary,
    chatScripts: ChatRegexScripts,
    clock: UpdatedAtClock,
    connectionId: Uuid,
    chat: Chat,
    sample: String,
  ): List<PromptSection> {
    val captured = mutableListOf<PromptSection>()
    val requester =
      summaryRequester(chats, connections, chatScripts, generousEngine, macroContexts(chats), clock, captured)
    val reply = requester.request(
      chat,
      requester.speakers(chat),
      SummarySettings(summaryConnection = ConnectionPick.Chosen(connectionId)),
      sample,
    )
    assertIs<SummaryReply.Text>(reply)
    return captured
  }

  private companion object {
    val GENEROUS_LIMIT = 5.seconds
  }
}
