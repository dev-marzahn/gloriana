package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterNote
import dev.marzahn.gloriana.logic.characters.NoteRole
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.lorebook.DepthRole
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.KeyLogic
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
import dev.marzahn.gloriana.logic.prompt.macros.ClockReading
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.template.ejs.EjsRenderer
import dev.marzahn.gloriana.logic.template.ejs.ResourceEjsLibrary
import dev.marzahn.gloriana.logic.template.engine.QuickJsScriptEngine
import dev.marzahn.gloriana.logic.tokens.CountCache
import dev.marzahn.gloriana.logic.tokens.JTokkitTokens
import dev.marzahn.gloriana.logic.tokens.LocalTokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Measurement
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.State
import kotlinx.benchmark.Warmup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.uuid.Uuid

private const val PRESET_ENTRIES = 30
private const val LOREBOOK_ENTRIES = 200
private const val MESSAGES = 100
private const val CONTEXT_TOKENS = 128_000
private const val NOTHING_CACHED = 0
private const val IN_CHAT_DEPTHS = 5

private val markers = listOf(
  "worldInfoBefore",
  "personaDescription",
  "charDescription",
  "charPersonality",
  "scenario",
  "worldInfoAfter",
  "dialogueExamples",
  "chatHistory",
)

private val positions = listOf(
  EntryPosition.BeforeCharacter,
  EntryPosition.AfterCharacter,
  EntryPosition.AtDepth,
  EntryPosition.ExamplesBottom,
)

private val prose = "The tide rolls over the old stones of {{user}}'s harbor while {{char}} watches the light. "
  .repeat(3)

private fun presetEntry(index: Int): PresetEntry {
  val marker = markers.getOrNull(index)
  val inChat = index % 7 == 0 && marker == null
  return PresetEntry(
    id = Uuid.random(),
    identifier = marker ?: "custom$index",
    name = marker ?: "Custom $index",
    text = if (marker == null) "Rule $index for {{char}}: $prose" else "",
    filledByApp = marker != null,
    enabled = true,
    role = EntryRole.System,
    placement = if (inChat) EntryPlacement.InChat(index % IN_CHAT_DEPTHS) else EntryPlacement.Relative,
  )
}

private fun lorebookEntry(index: Int) = LorebookEntry(
  Uuid.random(),
  LorebookEntryFields(
    keys = listOf("place$index", "Name $index", "/regex$index/i"),
    secondaryKeys = if (index % 4 == 0) listOf("night", "storm$index") else emptyList(),
    keyLogic = KeyLogic.entries[index % KeyLogic.entries.size],
    comment = "Entry $index",
    content = "Lore $index about {{char}}. $prose",
    constant = index % 25 == 0,
    order = index % 13,
    position = positions[index % positions.size],
    depth = index % 6,
    role = DepthRole.entries[index % DepthRole.entries.size],
    scanDepth = if (index % 2 == 0) MESSAGES else null,
    matchWholeWords = index % 3 != 0,
  ),
)

private fun lorebooks(): List<AppliedLorebook> = LorebookScope.entries.mapIndexed { book, scope ->
  val perBook = LOREBOOK_ENTRIES / LorebookScope.entries.size
  val entries = (0 until perBook).map { lorebookEntry(book * perBook + it) }
  AppliedLorebook(Lorebook(Uuid.random(), "Book $book", scope == LorebookScope.Global, entries), scope)
}

private fun messageText(index: Int) = "We sailed past place$index at night, Name ${index + MESSAGES} waved. $prose"

private fun message(index: Int) = ChatMessage(
  id = Uuid.random(),
  position = index.toLong(),
  role = if (index % 2 == 0) MessageRole.User else MessageRole.Character,
  speakingCharacterId = null,
  hidden = false,
  shown = Swipe(Uuid.random(), 0, messageText(index), "", SwipeEnd.Complete),
  swipeCount = 1,
  failedNewSwipe = null,
)

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
class PromptAssemblyBenchmark {
  private val assembly = PromptAssembly(
    LocalTokenCounter(JTokkitTokens(CountCache(NOTHING_CACHED))),
    EjsRenderer(QuickJsScriptEngine(Dispatchers.Default), ResourceEjsLibrary),
  )
  private val source = PromptSource(
    CharacterFields(
      name = "Ada",
      description = "{{char}} keeps a lighthouse. $prose",
      personality = "calm",
      scenario = "{{user}} arrives at night.",
      exampleMessages = "<START>{{user}}: Hi\n{{char}}: Hello",
      characterNote = CharacterNote("Remember the storm.", 2, NoteRole.System),
    ),
    Pronouns.None,
    PersonaInPrompt("Sam", "{{user}} is a sailor.", Pronouns.None),
    PresetContent((0 until PRESET_ENTRIES).map(::presetEntry), WrapperPrompts.Defaults, ContinuePostfix.Space),
    lorebooks(),
    cast = ChatCast.Empty,
  )
  private val messages = (0 until MESSAGES).map(::message)
  private val moment = MacroMoment(ClockReading(epochMillis = 1_709_647_620_000, utcOffsetSeconds = 0), seed = 7)
  private val target = PromptTarget(
    ConnectionFields(
      name = "Host",
      format = ApiFormat.OpenAiChatCompletions,
      baseUrl = "https://api.example.com/v1",
      model = "gpt-4o",
      hostContextTokens = CONTEXT_TOKENS,
    ),
    TokenFactor.Neutral,
  )

  @Benchmark
  fun assemble(): AssembledPrompt = runBlocking {
    assembly.assemble(source, messages, PromptAsk.NextReply, moment, Uuid.random(), target, Variables.None)
  }
}
