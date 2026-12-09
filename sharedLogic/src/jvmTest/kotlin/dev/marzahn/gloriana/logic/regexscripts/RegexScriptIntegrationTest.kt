package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatLibrary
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
import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookScope
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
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
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScope
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScriptRepository
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScriptTarget
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexTargetConsent
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.summary.SummaryConnection
import dev.marzahn.gloriana.logic.summary.SummaryReply
import dev.marzahn.gloriana.logic.summary.SummaryRequester
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.WindowTokenCounter
import dev.marzahn.gloriana.logic.template.ejs.ejsInTests
import dev.marzahn.gloriana.logic.template.engine.QuickJsScriptEngine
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
import kotlin.time.Instant
import kotlin.uuid.Uuid

class RegexScriptIntegrationTest {
  private fun basicPreset() = PresetContent(
    rows = listOf(
      PresetEntry(
        id = Uuid.random(),
        identifier = "worldInfoBefore",
        name = "worldInfoBefore",
        text = "",
        filledByApp = true,
        enabled = true,
        role = EntryRole.System,
        placement = EntryPlacement.Relative,
      ),
      PresetEntry(
        id = Uuid.random(),
        identifier = "chatHistory",
        name = "chatHistory",
        text = "",
        filledByApp = true,
        enabled = true,
        role = EntryRole.System,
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
    shown = Swipe(index = 0, text = text, reasoning = "", end = SwipeEnd.Complete),
    swipeCount = 1,
    failedNewSwipe = null,
  )

  private fun promptScript(
    name: String,
    find: String,
    replace: String,
    placement: RegexPlacement,
    markdownOnly: Boolean = false,
  ) = RegexScript(
    id = UuidV7IdFactory.newId(),
    scriptName = name,
    findRegex = find,
    replaceString = replace,
    placement = listOf(placement.code),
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
    chatCharacters: Set<Uuid> = emptySet(),
  ) = PromptSource(
    character = CharacterFields(name = "Aria"),
    characterPronouns = Pronouns.None,
    persona = PersonaInPrompt(name = "You", description = "", pronouns = Pronouns.None),
    preset = basicPreset(),
    lorebooks = lorebooks,
    chatCharacters = chatCharacters,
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
    val assembled = PromptAssembly(lengthCounter(), ejsInTests).assemble(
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
    engine: QuickJsScriptEngine,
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
      characters = CharacterLookup(chats.database.characterDao()),
      personas = chats.personas.prompts,
      connections = connections.repository,
      tokenFactors = connections.tokenFactors,
      api = stubApi,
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

  private fun regexRepo(chats: ChatLibrary, clock: UpdatedAtClock) = RegexScriptRepository(
    chats.database,
    chats.database.regexScriptDao(),
    clock,
    Tombstones(chats.database, clock),
  )

  private fun macroContexts(chats: ChatLibrary) = ChatMacroContexts(
    chats.repository,
    CharacterLookup(chats.database.characterDao()),
    chats.personas.prompts,
    MacroMoments { fixedMoment },
    chats.variables,
  )

  @Test
  fun summarisationScopedScriptChangesSummarisationRequestAndNothingElse(@TempDir dir: Path) = runBlocking {
    val fixture = RenderingFixtures.byName("summarisation-regex")
    val fixtureScript = checkNotNull(
      RegexScriptJson.fromJsonObject(
        fixture.regexScripts.single().script,
        UuidV7IdFactory.newId(),
        setOf(RegexScope.Summarisation),
      ),
    )
    val marker = checkNotNull(fixture.marker)

    ChatLibrary(dir).use { chats ->
      ConnectionLibrary(dir, database = chats.database).use { connections ->
        val clock = UpdatedAtClock()
        val repo = regexRepo(chats, clock)
        val consent = RegexTargetConsent(chats.database, chats.database.regexScriptDao(), clock)
        repo.save(fixtureScript)
        val chatScripts = ChatRegexScripts(repo, consent)
        val chat = chats.started(chats.newChat(chats.character()))
        val connection = connections.created(draft())
        val engine = QuickJsScriptEngine(Dispatchers.Default)
        val contexts = macroContexts(chats)
        val sample = "We log every lantern watch. [SUMMARISE-NOTE]"
        assertTrue(chatScripts.forChat(chat).isEmpty())

        val assembled = PromptAssembly(lengthCounter(), ejsInTests).assemble(
          promptSource(chatScripts.forChat(chat), chatCharacters = chat.characterIds.toSet()),
          listOf(message(MessageRole.Character, sample, position = 0)),
          PromptAsk.NextReply,
          fixedMoment,
          chat.id,
          target(contextTokens = Int.MAX_VALUE),
          Variables.None,
        )
        assertTrue(assembled.promptSections.none { marker in it.text })

        DisplayRegexRunner(chatScripts, engine, chats.repository, contexts).use { runner ->
          val snapshot = runner.prepareChat(chat)
          val displayed = runner.apply(UuidV7IdFactory.newId(), 0, sample, snapshot)
          assertEquals(sample, displayed.text)
          assertFalse(marker in displayed.text)
        }

        val captured = mutableListOf<PromptSection>()
        val requester = summaryRequester(chats, connections, chatScripts, engine, contexts, clock, captured)
        val reply = requester.request(
          chat,
          requester.speakers(chat),
          SummarySettings(summaryConnection = SummaryConnection.Chosen(connection.id)),
          sample,
        )
        assertIs<SummaryReply.Text>(reply)
        assertTrue(captured.any { marker in it.text } && captured.none { "[SUMMARISE-NOTE]" in it.text })
        val summaryLogId = chats.contextLogs.logs(chat.id).first().first().id
        assertEquals(
          listOf(fixtureScript.scriptName),
          checkNotNull(chats.contextLogs.log(summaryLogId).first()).used.regexScripts,
        )
      }
    }
  }

  @Test
  fun chatRegexScriptsOrdersGlobalThenPresetThenCharacter(@TempDir dir: Path) = runBlocking {
    ChatLibrary(dir).use { chats ->
      val clock = UpdatedAtClock()
      val repo = RegexScriptRepository(
        chats.database,
        chats.database.regexScriptDao(),
        clock,
        Tombstones(chats.database, clock),
      )
      val chat = chats.started(chats.newChat(chats.character()))
      val characterId = chat.characterIds.first()
      val characterScript = RegexScript(
        id = UuidV7IdFactory.newId(),
        scriptName = "Character",
        findRegex = "/a/g",
        replaceString = "c",
        scopes = setOf(RegexScope.Character),
      )
      val presetScript = RegexScript(
        id = UuidV7IdFactory.newId(),
        scriptName = "Preset",
        findRegex = "/a/g",
        replaceString = "p",
        scopes = setOf(RegexScope.Preset),
      )
      val globalScript = RegexScript(
        id = UuidV7IdFactory.newId(),
        scriptName = "Global",
        findRegex = "/a/g",
        replaceString = "g",
        scopes = setOf(RegexScope.Global),
      )
      repo.save(characterScript)
      repo.setTargets(characterScript.id, setOf(RegexScriptTarget.Character(characterId)))
      repo.save(presetScript)
      repo.setTargets(presetScript.id, setOf(RegexScriptTarget.Preset(chat.presetId)))
      repo.save(globalScript)

      val consent = RegexTargetConsent(chats.database, chats.database.regexScriptDao(), clock)
      val chatScripts = ChatRegexScripts(repo, consent)
      val presetTarget = RegexScriptTarget.Preset(chat.presetId)
      val characterTarget = RegexScriptTarget.Character(characterId)

      assertEquals(listOf("Global"), chatScripts.forChat(chat).map { it.scriptName })

      consent.setAllowed(presetTarget, allowed = true)
      assertEquals(listOf("Global", "Preset"), chatScripts.forChat(chat).map { it.scriptName })

      consent.setAllowed(characterTarget, allowed = true)
      assertEquals(listOf("Global", "Preset", "Character"), chatScripts.forChat(chat).map { it.scriptName })

      consent.setAllowed(presetTarget, allowed = false)
      assertEquals(listOf("Global", "Character"), chatScripts.forChat(chat).map { it.scriptName })
    }
  }

  @Test
  fun summarisationScopedCharacterScriptWaitsForConsent(@TempDir dir: Path) = runBlocking {
    ChatLibrary(dir).use { chats ->
      val clock = UpdatedAtClock()
      val repo = regexRepo(chats, clock)
      val consent = RegexTargetConsent(chats.database, chats.database.regexScriptDao(), clock)
      val chat = chats.started(chats.newChat(chats.character()))
      val characterTarget = RegexScriptTarget.Character(chat.characterIds.first())
      val script = RegexScript(
        id = UuidV7IdFactory.newId(),
        scriptName = "Character Summary",
        findRegex = "/a/g",
        replaceString = "b",
        scopes = setOf(RegexScope.Character, RegexScope.Summarisation),
      )
      repo.save(script)
      repo.setTargets(script.id, setOf(characterTarget))
      val chatScripts = ChatRegexScripts(repo, consent)

      assertEquals(emptyList(), chatScripts.forSummarisation())
      consent.setAllowed(characterTarget, allowed = true)
      assertEquals(listOf("Character Summary"), chatScripts.forSummarisation().map { it.scriptName })
    }
  }
}
