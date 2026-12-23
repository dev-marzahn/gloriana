package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterNote
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.connection.api.ExampleSide
import dev.marzahn.gloriana.logic.connection.api.ExampleSpeaker
import dev.marzahn.gloriana.logic.connection.api.ExampleTurnSection
import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookScope
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoment
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.roles.PromptRole.Assistant
import dev.marzahn.gloriana.logic.roles.PromptRole.System
import dev.marzahn.gloriana.logic.roles.PromptRole.User
import dev.marzahn.gloriana.logic.summary.MessageRange
import dev.marzahn.gloriana.logic.summary.Snippet
import dev.marzahn.gloriana.logic.summary.StaleCause
import dev.marzahn.gloriana.logic.template.ejs.ejsInTests
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private fun entry(
  identifier: String,
  text: String = "",
  filledByApp: Boolean = false,
  enabled: Boolean = true,
  role: PromptRole = PromptRole.System,
  placement: EntryPlacement = EntryPlacement.Relative,
) = PresetEntry(Uuid.random(), identifier, identifier, text, filledByApp, enabled, role, placement)

private fun marker(identifier: String) = entry(identifier, filledByApp = true)

private fun message(role: MessageRole, text: String, hidden: Boolean = false, position: Long = 0) = ChatMessage(
  Uuid.random(),
  position,
  role,
  null,
  hidden,
  Swipe(Uuid.random(), 0, text, "", SwipeEnd.Complete),
  1,
  failedNewSwipe = null,
)

private fun snippet(
  layer: Int,
  position: Long,
  text: String,
  staleCause: StaleCause? = null,
  range: MessageRange? = null,
  coveredBy: Uuid? = null,
) = Snippet(Uuid.random(), Uuid.random(), layer, position, text, staleCause, edited = false, range, coveredBy)

private val persona = PersonaInPrompt("Sam", "{{user}} is a sailor.", Pronouns.None)

private val fullOrder = listOf(
  entry("main", "Write {{char}}'s next reply."),
  marker("worldInfoBefore"),
  marker("personaDescription"),
  marker("charDescription"),
  marker("charPersonality"),
  marker("scenario"),
  marker("dialogueExamples"),
  marker("chatHistory"),
  entry("jailbreak", "Stay in character."),
)

private fun assembledPrompt(
  character: CharacterFields,
  entries: List<PresetEntry> = fullOrder,
  messages: List<ChatMessage> = emptyList(),
  wrappers: WrapperPrompts = WrapperPrompts.Defaults,
  lorebooks: List<AppliedLorebook> = emptyList(),
  ask: PromptAsk = PromptAsk.NextReply,
  summary: PromptSummary = PromptSummary.None,
): AssembledPrompt = runBlocking {
  PromptAssembly(lengthCounter(), ejsInTests).assemble(
    PromptSource(
      character,
      Pronouns.None,
      persona,
      PresetContent(entries, wrappers, ContinuePostfix.Default),
      lorebooks,
      cast = ChatCast.Empty,
      summary = summary,
    ),
    messages,
    ask,
    fixedMoment,
    Uuid.random(),
    target(contextTokens = Int.MAX_VALUE),
    Variables.None,
  )
}

private fun assembled(
  character: CharacterFields,
  entries: List<PresetEntry> = fullOrder,
  messages: List<ChatMessage> = emptyList(),
  wrappers: WrapperPrompts = WrapperPrompts.Defaults,
  ask: PromptAsk = PromptAsk.NextReply,
): List<Pair<PromptRole, String>> =
  assembledPrompt(character, entries, messages, wrappers, ask = ask).promptSections.map { it.role to it.text }

private fun constantLore(comment: String, position: EntryPosition) = LorebookEntry(
  Uuid.random(),
  LorebookEntryFields(comment = comment, content = comment, constant = true, position = position, depth = 4),
)

class PromptAssemblyTest {
  @Test
  fun everyMarkerIsFilledInPresetOrderWithNamesExpanded() {
    val character = CharacterFields(
      name = "Ada",
      description = "{{char}} keeps a lighthouse.",
      personality = "calm",
      scenario = "{{user}} arrives at night.",
      exampleMessages = "<START>{{user}}: Hi\n{{char}}: Hello",
    )

    val sections = assembled(
      character,
      messages = listOf(message(MessageRole.Character, "Welcome, Sam."), message(MessageRole.User, "Thanks")),
    )

    assertEquals(
      listOf(
        System to "Write Ada's next reply.",
        System to "Sam is a sailor.",
        System to "Ada keeps a lighthouse.",
        System to "calm",
        System to "Sam arrives at night.",
        System to WrapperPrompt.NewExampleChat.default(),
        System to "Hi",
        System to "Hello",
        System to WrapperPrompt.NewChat.default(),
        Assistant to "Welcome, Sam.",
        User to "Thanks",
        System to "Stay in character.",
      ),
      sections,
    )
  }

  @Test
  fun chatMessagesGoAsStoredSinceTheirMacrosWereExpandedWhenTheyWereWritten() {
    val stored = "{{user}} rolls {{roll::d6}} at {{time}}."

    val sections = assembled(
      CharacterFields(name = "Ada"),
      entries = listOf(marker("chatHistory")),
      messages = listOf(message(MessageRole.Character, stored), message(MessageRole.User, stored)),
    )

    assertEquals(
      listOf(System to WrapperPrompt.NewChat.default(), Assistant to stored, User to stored),
      sections,
    )
  }

  @Test
  fun disabledEntriesBlankFieldsAndLorebooksAddNothing() {
    val entries = listOf(entry("main", "Main", enabled = false)) + fullOrder.drop(1)

    val sections = assembled(CharacterFields(name = "Ada"), entries)

    assertEquals(
      listOf(System to "Sam is a sailor.", System to WrapperPrompt.NewChat.default(), System to "Stay in character."),
      sections,
    )
  }

  @Test
  fun theCharactersOwnPromptsReplaceMainAndPostHistoryKeepingTheOriginalWhereAsked() {
    val character = CharacterFields(
      name = "Ada",
      systemPrompt = "{{original}} Speak like {{char}}.",
      postHistoryInstructions = "Never break the fourth wall.",
    )

    val sections = assembled(character, listOf(fullOrder.first(), fullOrder.last()))

    assertEquals(
      listOf(System to "Write Ada's next reply. Speak like Ada.", System to "Never break the fourth wall."),
      sections,
    )
  }

  @Test
  fun hiddenAndEmptyMessagesAreLeftOutOfTheHistory() {
    val messages = listOf(
      message(MessageRole.User, "Seen"),
      message(MessageRole.Character, "Hidden", hidden = true),
      message(MessageRole.Character, ""),
      message(MessageRole.Character, "Also seen"),
    )

    val sections = assembled(CharacterFields(name = "Ada"), listOf(marker("chatHistory")), messages)

    assertEquals(
      listOf(System to WrapperPrompt.NewChat.default(), User to "Seen", Assistant to "Also seen"),
      sections,
    )
  }

  @Test
  fun inChatSectionsGoBeforeTheLastDepthMessagesAndTheCharacterNoteComesLastAtItsDepth() {
    val note = CharacterNote("Note for {{char}}", 1, PromptRole.User)
    val character = CharacterFields(name = "Ada", characterNote = note)
    val entries = listOf(
      marker("chatHistory"),
      entry("deep", "Deep", placement = EntryPlacement.InChat(10)),
      entry("one", "One", role = PromptRole.Assistant, placement = EntryPlacement.InChat(1)),
      entry("end", "End", placement = EntryPlacement.InChat(0)),
    )
    val messages = listOf(message(MessageRole.User, "First"), message(MessageRole.Character, "Second"))

    val sections = assembled(character, entries, messages, WrapperPrompts.Defaults.with(WrapperPrompt.NewChat, ""))

    assertEquals(
      listOf(
        System to "Deep",
        User to "First",
        Assistant to "One",
        User to "Note for Ada",
        Assistant to "Second",
        System to "End",
      ),
      sections,
    )
  }

  @Test
  fun everythingAtOneDepthAndRoleIsOneMessagePresetFirstThenAuthorsNoteCharacterNoteAndLoreEachLoggedApart() {
    val note = CharacterNote("Note for {{char}}", 4, PromptRole.System)
    val character = CharacterFields(name = "Ada", characterNote = note)
    val entries = listOf(
      marker("chatHistory"),
      entry("first", "First preset", placement = EntryPlacement.InChat(4)),
      entry("second", "Second preset", placement = EntryPlacement.InChat(4)),
    )
    val lore = listOf(
      constantLore("Depth lore", EntryPosition.AtDepth),
      constantLore("Note lore", EntryPosition.AuthorsNoteTop),
    )
    val world = Lorebook(Uuid.random(), "World", true, lore)

    val prompt = assembledPrompt(
      character,
      entries,
      listOf(message(MessageRole.User, "Hi")),
      WrapperPrompts.Defaults.with(WrapperPrompt.NewChat, ""),
      listOf(AppliedLorebook(world, LorebookScope.Global)),
    )

    val merged = assertIs<CountedSection.Merged>(prompt.sections.first())
    assertEquals(
      System to listOf("First preset", "Second preset", "Note lore", "Note for Ada", "Depth lore").joinToString("\n"),
      merged.section.role to merged.section.text,
    )
    assertEquals(
      listOf(
        SectionOrigin.Entry("first", null) to "First preset",
        SectionOrigin.Entry("second", null) to "Second preset",
        SectionOrigin.Lorebook("Note lore") to "Note lore",
        SectionOrigin.CharacterNote to "Note for Ada",
        SectionOrigin.Lorebook("Depth lore") to "Depth lore",
      ),
      merged.parts.map { it.origin to it.text },
    )
    assertEquals(merged.section.text.length, merged.count.tokens)
    assertEquals(merged.parts.map { it.text.length }, merged.parts.map { it.count.tokens })
    assertEquals(listOf(User to "Hi"), prompt.promptSections.drop(1).map { it.role to it.text })
  }

  @Test
  fun inChatSectionsAreDroppedWhenThePresetSendsNoHistory() {
    val entries = listOf(entry("main", "Main"), entry("note", "Note", placement = EntryPlacement.InChat(0)))

    assertEquals(listOf(System to "Main"), assembled(CharacterFields(name = "Ada"), entries))
  }

  @Test
  fun theContinuedMessageIsSentAsStoredBeforeTheContinueNudge() {
    val sections = assembled(
      CharacterFields(name = "Ada"),
      listOf(marker("chatHistory")),
      listOf(message(MessageRole.Character, "Earlier."), message(MessageRole.Character, "In parts.")),
      WrapperPrompts.Defaults.with(WrapperPrompt.NewChat, ""),
      PromptAsk.Continuation,
    )

    assertEquals(
      listOf(
        Assistant to "Earlier.",
        Assistant to "In parts.",
        System to WrapperPrompt.ContinueNudge.default(),
      ),
      sections,
    )
  }

  @Test
  fun eachExampleBlockGetsItsOwnHeadingAndASectionPerSpeakerTurn() {
    val character = CharacterFields(
      name = "Ada",
      exampleMessages = """
        <start>
        {{user}}: One
        {{char}}: Two
        more
        <START>

        <START>Notes only<START>{{char}}: Three
      """.trimIndent(),
    )

    val sections = assembledPrompt(character, listOf(marker("dialogueExamples"))).promptSections

    val heading = WrapperPrompt.NewExampleChat.default()
    val sam = ExampleSpeaker(ExampleSide.User, "Sam")
    val ada = ExampleSpeaker(ExampleSide.Character, "Ada")
    assertEquals(
      listOf(
        Triple(System, heading, null),
        Triple(System, "One", sam),
        Triple(System, "Two\nmore", ada),
        Triple(System, heading, null),
        Triple(System, heading, null),
        Triple(System, "Three", ada),
      ),
      sections.map { Triple(it.role, it.text, (it as? ExampleTurnSection)?.speaker) },
    )
  }

  @Test
  fun summaryAndSumPlaceSnippetsInOrderIncludingStaleAndExcludeCoveredMessages() {
    val deeper = snippet(layer = 2, position = 0, text = "Layer 2 oldest.")
    val middle = snippet(layer = 1, position = 1, text = "Layer 1 stale.", staleCause = StaleCause.Changed)
    val recentFirst = snippet(layer = 0, position = 2, text = "Layer 0 older.", range = MessageRange(0, 1))
    val recentSecond = snippet(layer = 0, position = 3, text = "Layer 0 newer.", range = MessageRange(2, 3))
    val summary = PromptSummary(listOf(deeper, middle, recentFirst, recentSecond), lastCoveredPosition = 3)
    val messages = listOf(
      message(MessageRole.Character, "Covered 0", position = 0),
      message(MessageRole.User, "Covered 1", position = 1),
      message(MessageRole.Character, "Covered 3", position = 3),
      message(MessageRole.User, "Verbatim 4", position = 4),
      message(MessageRole.Character, "Verbatim 5", position = 5),
    )
    val summaries = listOf("Layer 2 oldest.", "Layer 1 stale.", "Layer 0 older.", "Layer 0 newer.")
    val expectedSummary = summaries.joinToString("\n\n")

    val withSummary = assembledPrompt(
      CharacterFields(name = "Ada"),
      entries = listOf(entry("summary", "Story so far:\n{{summary}}"), marker("chatHistory")),
      messages = messages,
      wrappers = WrapperPrompts.Defaults.with(WrapperPrompt.NewChat, ""),
      summary = summary,
    )
    val withAlias = assembledPrompt(
      CharacterFields(name = "Ada"),
      entries = listOf(entry("summary", "Story so far:\n{{sum}}"), marker("chatHistory")),
      messages = messages,
      wrappers = WrapperPrompts.Defaults.with(WrapperPrompt.NewChat, ""),
      summary = summary,
    )

    val expectedSections = listOf(
      System to "Story so far:\n$expectedSummary",
      User to "Verbatim 4",
      Assistant to "Verbatim 5",
    )
    assertEquals(expectedSections, withSummary.promptSections.map { it.role to it.text })
    assertEquals(expectedSections, withAlias.promptSections.map { it.role to it.text })
    assertFalse(withSummary.summaryLeftOut)
    assertFalse(withAlias.summaryLeftOut)
  }

  @Test
  fun summaryLeftOutIsReportedOnlyWhenSnippetsExistAndNoPlacedMacroExpandsThem() {
    val summary = PromptSummary(listOf(snippet(layer = 0, position = 0, text = "Earlier.")), lastCoveredPosition = 1)
    val messages = listOf(message(MessageRole.User, "Now", position = 2))

    val withoutMacro = assembledPrompt(
      CharacterFields(name = "Ada"),
      entries = listOf(entry("main", "Write a reply."), marker("chatHistory")),
      messages = messages,
      summary = summary,
    )
    val disabledEntry = assembledPrompt(
      CharacterFields(name = "Ada"),
      entries = listOf(entry("summary", "{{summary}}", enabled = false), marker("chatHistory")),
      messages = messages,
      summary = summary,
    )
    val droppedInChat = assembledPrompt(
      CharacterFields(name = "Ada"),
      entries = listOf(entry("main", "Main"), entry("summary", "{{summary}}", placement = EntryPlacement.InChat(0))),
      messages = messages,
      summary = summary,
    )
    val noSnippets = assembledPrompt(
      CharacterFields(name = "Ada"),
      entries = listOf(entry("main", "Write a reply."), marker("chatHistory")),
      messages = messages,
      summary = PromptSummary.None,
    )

    assertTrue(withoutMacro.summaryLeftOut)
    assertTrue(disabledEntry.summaryLeftOut)
    assertTrue(droppedInChat.summaryLeftOut)
    assertFalse(noSnippets.summaryLeftOut)
  }

  @Test
  fun anUnplacedOutletExpandingSummaryDoesNotSatisfySummaryPlacementForAnotherEntryWithTheSameText() {
    val summary = PromptSummary(listOf(snippet(layer = 0, position = 0, text = "Same text.")), lastCoveredPosition = 0)
    val outletWithSummary = LorebookEntry(
      Uuid.random(),
      LorebookEntryFields(
        comment = "Outlet",
        content = "{{summary}}",
        constant = true,
        position = EntryPosition.Outlet,
      ),
    )
    val placedLiteral = LorebookEntry(
      Uuid.random(),
      LorebookEntryFields(
        comment = "Literal",
        content = "Same text.",
        constant = true,
        position = EntryPosition.BeforeCharacter,
      ),
    )
    val placedSummary = LorebookEntry(
      Uuid.random(),
      LorebookEntryFields(
        comment = "Summary lore",
        content = "{{summary}}",
        constant = true,
        position = EntryPosition.BeforeCharacter,
      ),
    )
    val entries = listOf(marker("worldInfoBefore"), marker("chatHistory"))

    val onlyOutletExpanded = assembledPrompt(
      CharacterFields(name = "Ada"),
      entries = entries,
      lorebooks = listOf(
        AppliedLorebook(
          Lorebook(Uuid.random(), "World", true, listOf(outletWithSummary, placedLiteral)),
          LorebookScope.Global,
        ),
      ),
      summary = summary,
    )
    val placedExpanded = assembledPrompt(
      CharacterFields(name = "Ada"),
      entries = entries,
      lorebooks = listOf(
        AppliedLorebook(Lorebook(Uuid.random(), "World", true, listOf(placedSummary)), LorebookScope.Global),
      ),
      summary = summary,
    )

    assertTrue(onlyOutletExpanded.summaryLeftOut)
    assertFalse(placedExpanded.summaryLeftOut)
  }

  @Test
  fun blankOnlySnippetsReportNeitherSummaryTextNorSummaryLeftOut() {
    val blankSummary = PromptSummary(listOf(snippet(layer = 0, position = 0, text = "   ")), lastCoveredPosition = 0)

    val withMacro = assembledPrompt(
      CharacterFields(name = "Ada"),
      entries = listOf(entry("summary", "{{summary}}"), marker("chatHistory")),
      summary = blankSummary,
    )
    val withoutMacro = assembledPrompt(
      CharacterFields(name = "Ada"),
      entries = listOf(entry("main", "Write a reply."), marker("chatHistory")),
      summary = blankSummary,
    )

    assertFalse(withMacro.summaryLeftOut)
    assertFalse(withoutMacro.summaryLeftOut)
  }

  @Test
  fun loreScanAndEjsReadOnlyTheVerbatimWindow() {
    val summary = PromptSummary(listOf(snippet(layer = 0, position = 0, text = "Covered.")), lastCoveredPosition = 1)
    val messages = listOf(
      message(MessageRole.User, "Secret lighthouse keyword", position = 0),
      message(MessageRole.Character, "Old reply", position = 1),
      message(MessageRole.User, "Recent harbor message", position = 2),
    )
    val coveredKeyEntry = LorebookEntry(
      Uuid.random(),
      LorebookEntryFields(
        comment = "Covered lore",
        keys = listOf("lighthouse"),
        content = "From covered",
        position = EntryPosition.BeforeCharacter,
      ),
    )
    val windowKeyEntry = LorebookEntry(
      Uuid.random(),
      LorebookEntryFields(
        comment = "Window lore",
        keys = listOf("harbor"),
        content = "From window",
        position = EntryPosition.BeforeCharacter,
      ),
    )
    val book = AppliedLorebook(
      Lorebook(Uuid.random(), "World", true, listOf(coveredKeyEntry, windowKeyEntry)),
      LorebookScope.Global,
    )

    val prompt = assembledPrompt(
      CharacterFields(name = "Ada"),
      entries = listOf(
        marker("worldInfoBefore"),
        entry("ejs", "count=<%= getChatMessages().length %>;last=<%= lastUserMessage %>"),
        marker("chatHistory"),
      ),
      messages = messages,
      wrappers = WrapperPrompts.Defaults.with(WrapperPrompt.NewChat, ""),
      lorebooks = listOf(book),
      summary = summary,
    )

    assertEquals(listOf("Window lore"), prompt.fired.map { it.name })
    assertEquals(
      listOf(
        System to "From window",
        System to "count=1;last=Recent harbor message",
        User to "Recent harbor message",
      ),
      prompt.promptSections.map { it.role to it.text },
    )
  }
}

private fun WrapperPrompt.default() = WrapperPrompts.Defaults[this]
