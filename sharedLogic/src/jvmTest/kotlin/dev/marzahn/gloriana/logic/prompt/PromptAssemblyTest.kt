package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterNote
import dev.marzahn.gloriana.logic.characters.NoteRole
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.connection.api.ExampleSide
import dev.marzahn.gloriana.logic.connection.api.ExampleSpeaker
import dev.marzahn.gloriana.logic.connection.api.ExampleTurnSection
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.connection.api.SectionRole.Assistant
import dev.marzahn.gloriana.logic.connection.api.SectionRole.System
import dev.marzahn.gloriana.logic.connection.api.SectionRole.User
import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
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
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoment
import dev.marzahn.gloriana.logic.template.ejs.ejsInTests
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private fun entry(
  identifier: String,
  text: String = "",
  filledByApp: Boolean = false,
  enabled: Boolean = true,
  role: EntryRole = EntryRole.System,
  placement: EntryPlacement = EntryPlacement.Relative,
) = PresetEntry(Uuid.random(), identifier, identifier, text, filledByApp, enabled, role, placement)

private fun marker(identifier: String) = entry(identifier, filledByApp = true)

private fun message(role: MessageRole, text: String, hidden: Boolean = false) =
  ChatMessage(Uuid.random(), 0, role, null, hidden, Swipe(0, text, "", SwipeEnd.Complete), 1, failedNewSwipe = null)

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
): AssembledPrompt = runBlocking {
  PromptAssembly(lengthCounter(), ejsInTests).assemble(
    PromptSource(
      character,
      Pronouns.None,
      persona,
      PresetContent(entries, wrappers, ContinuePostfix.Default),
      lorebooks,
      chatCharacters = emptySet(),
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
): List<Pair<SectionRole, String>> =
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
    val character = CharacterFields(name = "Ada", characterNote = CharacterNote("Note for {{char}}", 1, NoteRole.User))
    val entries = listOf(
      marker("chatHistory"),
      entry("deep", "Deep", placement = EntryPlacement.InChat(10)),
      entry("one", "One", role = EntryRole.Assistant, placement = EntryPlacement.InChat(1)),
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
    val note = CharacterNote("Note for {{char}}", 4, NoteRole.System)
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
      System to "First preset\nSecond preset\nNote lore\nNote for Ada\nDepth lore",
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
      exampleMessages = "<start>\n{{user}}: One\n{{char}}: Two\nmore\n<START>\n\n" +
        "<START>Notes only<START>{{char}}: Three",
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
}

private fun WrapperPrompt.default() = WrapperPrompts.Defaults[this]
