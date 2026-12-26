package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookScope
import dev.marzahn.gloriana.logic.lorebook.ScanSource
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.FilledWith
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoment
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.template.ejs.EjsError
import dev.marzahn.gloriana.logic.template.ejs.EjsRenderer
import dev.marzahn.gloriana.logic.template.ejs.ejsInTests
import dev.marzahn.gloriana.logic.template.ejs.timedEjs
import dev.marzahn.gloriana.logic.variables.VariableWrite
import dev.marzahn.gloriana.logic.variables.VariableWrites
import dev.marzahn.gloriana.logic.variables.Variables
import dev.marzahn.gloriana.logic.variables.appliedTo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

private fun ownEntry(text: String) =
  PresetEntry(Uuid.random(), "main", "Main", text, false, true, PromptRole.System, EntryPlacement.Relative)

private fun marker(identifier: String) =
  PresetEntry(Uuid.random(), identifier, identifier, "", true, true, PromptRole.System, EntryPlacement.Relative)

private fun lorebook(vararg entries: LorebookEntryFields) = AppliedLorebook(
  Lorebook(Uuid.random(), "Coast", true, entries.map { LorebookEntry(Uuid.random(), it) }),
  LorebookScope.Global,
)

private val Ada = CharacterFields(name = "Ada")

private fun source(
  entries: List<PresetEntry>,
  character: CharacterFields = Ada,
  lorebooks: List<AppliedLorebook> = emptyList(),
  wrappers: WrapperPrompts = WrapperPrompts.Defaults,
) = PromptSource(
  character,
  Pronouns.None,
  PersonaInPrompt("Sam", "", Pronouns.None),
  PresetContent(entries, wrappers, ContinuePostfix.Default),
  lorebooks,
  cast = ChatCast.Empty,
)

private fun PromptSource.assembled(
  variables: Variables = Variables.None,
  contextTokens: Int = Int.MAX_VALUE,
  ejs: EjsRenderer = ejsInTests,
): AssembledPrompt = runBlocking {
  PromptAssembly(lengthCounter(), ejs).assemble(
    this@assembled,
    ChatInPrompt(Uuid.random(), emptyList(), variables),
    PromptAsk.NextReply,
    fixedMoment,
    target(contextTokens),
  )
}

private fun assembled(
  entries: List<PresetEntry>,
  character: CharacterFields = Ada,
  lorebooks: List<AppliedLorebook> = emptyList(),
  variables: Variables = Variables.None,
): AssembledPrompt = source(entries, character, lorebooks).assembled(variables)

private fun adaDescribedAs(description: String) = CharacterFields(name = "Ada", description = description)

private fun constantLore(content: String) = lorebook(LorebookEntryFields(content = content, constant = true))

private fun AssembledPrompt.texts() = promptSections.map { it.text }

private const val PINNED_RELEASE_OUTPUTS = "/ejs/fields-ejs-3.1.10.json"

private class GoldenCase(
  val name: String,
  val field: String,
  val template: String,
  val chat: Map<String, String>,
  val output: String,
)

private fun goldenCases(): List<GoldenCase> {
  val written = checkNotNull(GoldenCase::class.java.getResourceAsStream(PINNED_RELEASE_OUTPUTS)).use {
    it.readBytes().decodeToString()
  }
  return Json.parseToJsonElement(written).jsonArray.map { element ->
    val case = element.jsonObject
    fun text(key: String) = case.getValue(key).jsonPrimitive.content
    GoldenCase(
      name = text("name"),
      field = text("field"),
      template = text("template"),
      chat = case.getValue("chat").jsonObject.mapValues { (_, value) -> value.jsonPrimitive.content },
      output = text("output"),
    )
  }
}

private fun GoldenCase.sentHere(): String {
  val variables = Variables(chat = chat, global = emptyMap())
  val prompt = when (field) {
    "preset" -> assembled(listOf(ownEntry(template)), variables = variables)
    "description" -> assembled(listOf(marker("charDescription")), adaDescribedAs(template), variables = variables)
    "lore" -> assembled(listOf(marker("worldInfoBefore")), Ada, listOf(constantLore(template)), variables)
    else -> error("No field called $field")
  }
  return prompt.texts().single()
}

private fun String.withTheCharMacroExpanded() = replace("{{char}}", "Ada")

private fun AssembledPrompt.errors(): List<List<EjsError>> = sent.sections.map { section ->
  when (section) {
    is CountedSection.Single -> section.ejsErrors
    is CountedSection.Merged -> section.parts.flatMap { it.ejsErrors }
  }
}

private fun List<EjsError>.messages() = map { assertIs<EjsError.Threw>(it).message }

private const val LORE_BUDGET_OF_75 = 400

private val headingCounting =
  WrapperPrompts.Defaults.with(WrapperPrompt.NewExampleChat, "<% incvar('headings') %>[Sample]")

class EjsInPromptTest {
  private val cases = goldenCases()

  @Test
  fun eachFieldSendsWhatThePinnedReleaseRendersThenItsMacros() {
    val differing = cases.filter { it.sentHere() != it.output.withTheCharMacroExpanded() }
      .map { "${it.name}: expected ${it.output.withTheCharMacroExpanded()}, got ${it.sentHere()}" }

    assertEquals(emptyList(), differing)
  }

  @Test
  fun aPresetEntryACharacterFieldAndALorebookEntryRenderTheirEjsBeforeTheirMacros() {
    val prompt = assembled(
      entries = listOf(
        ownEntry("<%= 'Rule ' + (1 + 1) %> for {{char}}."),
        marker("worldInfoBefore"),
        marker("charDescription"),
      ),
      character = adaDescribedAs("<% if (char === 'Ada') { %>{{char}} keeps the light.<% } %>"),
      lorebooks = listOf(constantLore("<%= getvar('weather') %> over {{user}}.")),
      variables = Variables(chat = mapOf("weather" to "Rain"), global = emptyMap()),
    )

    assertEquals(listOf("Rule 2 for Ada.", "Rain over Sam.", "Ada keeps the light."), prompt.texts())
    assertEquals(listOf(emptyList<EjsError>(), emptyList(), emptyList()), prompt.errors())
  }

  @Test
  fun anEjsExpressionWritingTheCharMacroGivesTheCharactersName() {
    assertEquals(listOf("Ada"), assembled(listOf(ownEntry("<%= '{{char}}' %>"))).texts())
  }

  @Test
  fun brokenEjsLeavesTheFieldAsWrittenAndRecordsTheError() {
    val prompt = assembled(listOf(ownEntry("Before <% if ( %> after")))

    assertEquals(listOf("Before <% if ( %> after"), prompt.texts())
    assertIs<EjsError.Threw>(prompt.errors().single().single())
  }

  @Test
  fun aBrokenFieldIsSentWithoutItsMacrosExpanded() {
    assertEquals(listOf("<% if ( %>{{char}}"), assembled(listOf(ownEntry("<% if ( %>{{char}}"))).texts())
  }

  @Test
  fun aBrokenWrappedFieldIsSentInItsFrameWithoutItsMacrosExpandedOrWritten() {
    val prompt = source(
      entries = listOf(marker("scenario")),
      character = Ada.copy(scenario = "<% if ( %>{{incvar::n}}"),
      wrappers = WrapperPrompts.Defaults.with(WrapperPrompt.ScenarioFormat, "{{char}}'s scenario: {{scenario}}"),
    ).assembled()

    assertEquals(listOf("Ada's scenario: <% if ( %>{{incvar::n}}"), prompt.texts())
    assertEquals(1, prompt.errors().single().size)
    assertEquals(VariableWrites(), prompt.writes.variables.appliedTo(Variables.None))
  }

  @Test
  fun lorebookEntriesAtAMarkerArePartsNamingTheMarkerAndEntryBetweenTheWorldInfoFormatsParts() {
    val prompt = source(
      entries = listOf(marker("worldInfoBefore")),
      lorebooks = listOf(
        lorebook(
          LorebookEntryFields(comment = "Ash", content = "<% throw new Error('a') %>A", constant = true, order = 1),
          LorebookEntryFields(comment = "Birch", content = "B", constant = true, order = 2),
        ),
      ),
      wrappers = WrapperPrompts.Defaults.with(WrapperPrompt.WorldInfoFormat, "[Lore]\n{0}\n[End]"),
    ).assembled()

    val section = assertIs<CountedSection.Merged>(prompt.sent.sections.single())
    val lines = listOf("[Lore]", "<% throw new Error('a') %>A", "B", "[End]")
    assertEquals(lines.joinToString("\n"), section.section.text)
    val marker = SectionOrigin.Entry("worldInfoBefore", FilledWith.LorebookEntries)
    assertEquals(
      listOf(
        marker to "[Lore]\n",
        SectionOrigin.MarkedLore("worldInfoBefore", "Ash") to "<% throw new Error('a') %>A",
        SectionOrigin.MarkedLore("worldInfoBefore", "Birch") to "B",
        marker to "\n[End]",
      ),
      section.parts.map { it.origin to it.text },
    )
    assertEquals(listOf(0, 1, 0, 0), section.parts.map { it.ejsErrors.size })
  }

  @Test
  fun aCharacterMainPromptPutsTheRenderedMainPromptInPlaceOfOriginal() {
    val prompt = assembled(
      entries = listOf(ownEntry("<%= 'Ma' + 'in' %>")),
      character = Ada.copy(systemPrompt = "Before {{original}} after"),
    )

    assertEquals(listOf("Before Main after"), prompt.texts())
    assertEquals(listOf(emptyList<EjsError>()), prompt.errors())
  }

  @Test
  fun anOriginalWrittenByEjsInTheCharacterMainPromptIsFilledToo() {
    val prompt = assembled(
      entries = listOf(ownEntry("Main")),
      character = Ada.copy(systemPrompt = "<%= '{{orig' + 'inal}}' %>!"),
    )

    assertEquals(listOf("Main!"), prompt.texts())
  }

  @Test
  fun twoBrokenLorebookEntriesAtOneMarkerRecordBothErrors() {
    val prompt = assembled(
      entries = listOf(marker("worldInfoBefore")),
      lorebooks = listOf(
        lorebook(
          LorebookEntryFields(content = "<% throw new Error('a') %>A", constant = true, order = 1),
          LorebookEntryFields(content = "<% throw new Error('b') %>B", constant = true, order = 2),
        ),
      ),
    )

    val messages = prompt.errors().single().messages()
    assertEquals(2, messages.size)
    assertTrue(messages.any { it.endsWith("a") } && messages.any { it.endsWith("b") }, "$messages")
  }

  @Test
  fun aBrokenCharacterMainPromptOverABrokenMainPromptRecordsBothErrors() {
    val prompt = assembled(
      entries = listOf(ownEntry("<% throw 2 %>")),
      character = Ada.copy(systemPrompt = "<% throw 1 %>{{original}}"),
    )

    assertEquals(listOf("<% throw 1 %><% throw 2 %>"), prompt.texts())
    assertEquals(listOf("1", "2"), prompt.errors().single().messages().map { it.filter(Char::isDigit) })
  }

  @Test
  fun aLorebookEntryLeftOutForTheBudgetWritesNoVariables() {
    val prompt = source(
      entries = listOf(marker("worldInfoBefore")),
      lorebooks = listOf(
        lorebook(
          LorebookEntryFields(content = "Fits", constant = true, order = 2),
          LorebookEntryFields(content = "<% setvar('left', 'out') %>" + "x".repeat(200), constant = true, order = 1),
        ),
      ),
    ).assembled(contextTokens = LORE_BUDGET_OF_75)

    assertEquals(listOf("Fits"), prompt.texts())
    assertEquals(VariableWrites(), prompt.writes.variables.appliedTo(Variables.None))
  }

  @Test
  fun theNewExampleChatHeadingRendersOncePerGeneration() {
    val threeBlocks = listOf("One", "Two", "Three").joinToString("") { "<START>\n{{char}}: $it\n" }
    val prompt = source(
      entries = listOf(marker("dialogueExamples")),
      character = Ada.copy(exampleMessages = threeBlocks),
      wrappers = headingCounting,
    ).assembled()

    assertEquals(listOf("[Sample]", "One", "[Sample]", "Two", "[Sample]", "Three"), prompt.texts())
    assertEquals(
      VariableWrites(chat = mapOf("headings" to VariableWrite.Set("1"))),
      prompt.writes.variables.appliedTo(Variables.None),
    )
  }

  @Test
  fun anEndlessLoopLeavesTheFieldAsWrittenAndRecordsThatItRanOutOfTime() {
    val prompt = source(listOf(marker("charDescription")), adaDescribedAs("<% for (;;) {} %>Ada"))
      .assembled(ejs = timedEjs(perCall = 50.milliseconds, perTask = 500.milliseconds))

    assertEquals(listOf("<% for (;;) {} %>Ada"), prompt.texts())
    assertEquals(listOf(listOf<EjsError>(EjsError.FieldOutOfTime)), prompt.errors())
  }

  @Test
  fun aScannedCardFieldsIncrementsCountOncePerGeneration() {
    val description = "{{incvar::turns}}<% incvar('visits') %>Ada keeps the lighthouse."
    val scanningTheDescription = LorebookEntryFields(
      keys = listOf("lighthouse"),
      content = "Lore",
      alsoScans = setOf(ScanSource.CharacterDescription),
    )
    val prompt = assembled(
      entries = listOf(marker("worldInfoBefore"), marker("charDescription")),
      character = adaDescribedAs(description),
      lorebooks = listOf(lorebook(scanningTheDescription)),
    )

    assertEquals(listOf("Lore", "1Ada keeps the lighthouse."), prompt.texts())
    assertEquals(
      VariableWrites(chat = mapOf("turns" to VariableWrite.Set("1"), "visits" to VariableWrite.Set("1"))),
      prompt.writes.variables.appliedTo(Variables.None),
    )
  }

  @Test
  fun assemblyWritesNothingItselfAndHandsBackWhatEjsSet() {
    val prompt = assembled(listOf(ownEntry("<% setvar('mood', 'calm') %><%= getvar('mood') %>")))

    assertEquals(listOf("calm"), prompt.texts())
    assertEquals(
      VariableWrites(chat = mapOf("mood" to VariableWrite.Set("calm"))),
      prompt.writes.variables.appliedTo(Variables.None),
    )
  }
}
