package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.variables.VariableSession
import dev.marzahn.gloriana.logic.variables.Variables
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val ada = CharacterFields(
  name = "Ada",
  description = "{{char}} keeps a lighthouse.",
  personality = "calm",
  scenario = "{{user}} arrives at night.",
)

private val sam = PersonaInPrompt("Sam", "{{user}} sails with {{char}}.", Pronouns.None)

private val chatId = Uuid.parse("0190f7a2-3c4d-7e8f-9a0b-1c2d3e4f5a6b")

private fun context(
  character: CharacterFields = ada,
  seed: Long = fixedMoment.seed,
  clock: ClockReading = fixedMoment.clock,
  summary: String = "",
) = MacroContext.inChat(
  character, Pronouns.None, sam, MacroMoment(clock, seed), chatId, VariableSession(Variables.None), summary,
)

private fun expanded(
  text: String,
  character: CharacterFields = ada,
  seed: Long = fixedMoment.seed,
  clock: ClockReading = fixedMoment.clock,
  summary: String = "",
) = text.expandMacros(context(character, seed, clock, summary))

private fun expandedWithSeeds(text: String): Set<String> = (1L..200L).map { expanded(text, seed = it) }.toSet()

class MacroExpansionTest {
  @Test
  fun everyV1MacroHasOneRowInTheTable() {
    assertEquals(
      listOf(
        "char", "user", "persona", "description", "personality", "scenario", "summary", "time", "date", "weekday",
        "random", "pick", "roll", "newline", "trim", "noop", "//", "if", "else",
        "setvar", "getvar", "addvar", "incvar", "decvar",
        "setglobalvar", "getglobalvar", "addglobalvar", "incglobalvar", "decglobalvar",
      ),
      (coreMacros() + variableMacros()).map { it.name },
    )
  }

  @Test
  fun everyNameInTheV1TableResolvesToItsOwnRow() {
    val misrouted = v1Macros.rows.flatMap { row ->
      val spellings = row.names.flatMap { name ->
        if (row.matchesCase) listOf(name) else listOf(name, name.lowercase(), name.uppercase())
      }
      spellings.filter { v1Macros[it] !== row }
    }
    assertEquals(emptyList(), misrouted)
  }

  @Test
  fun charAndUserAreTheCharacterAndPersonaNames() {
    assertEquals("Ada meets Sam", expanded("{{char}} meets {{user}}"))
  }

  @Test
  fun personaIsThePersonaDescriptionWithItsMacrosExpanded() {
    assertEquals("Sam sails with Ada.", expanded("{{persona}}"))
  }

  @Test
  fun characterFieldsExpandUnderTheirNamesAndTheirCharAliases() {
    assertEquals(
      "Ada keeps a lighthouse.|calm|Sam arrives at night.",
      expanded("{{description}}|{{personality}}|{{scenario}}"),
    )
    assertEquals(
      "Ada keeps a lighthouse.|calm|Sam arrives at night.",
      expanded("{{charDescription}}|{{charPersonality}}|{{charScenario}}"),
    )
  }

  @Test
  fun namesMatchWhateverTheirCase() {
    assertEquals("Ada Sam calm", expanded("{{CHAR}} {{User}} {{CHARPERSONALITY}}"))
  }

  @Test
  fun summaryAndSumExpandVerbatimAndReportPlacement() {
    val summary = "Older events with {{char}} and {{summary}}."

    val byName = "{{summary}}".macroExpansion(context(summary = summary))
    val byAlias = "{{SUM}}".macroExpansion(context(summary = summary))
    val literalMacro = "{{summary}}".macroExpansion(context(summary = "{{summary}}"))
    val commented = "{{// {{summary}}}}".macroExpansion(context(summary = summary))
    val skippedBranch = "{{if .missing}}{{summary}}{{/if}}".macroExpansion(context(summary = summary))

    assertEquals(MacroExpansion.Complete(summary, placedSummary = true), byName)
    assertEquals(MacroExpansion.Complete(summary, placedSummary = true), byAlias)
    assertEquals(MacroExpansion.Complete("{{summary}}", placedSummary = true), literalMacro)
    assertEquals(MacroExpansion.Complete("", placedSummary = false), commented)
    assertEquals(MacroExpansion.Complete("", placedSummary = false), skippedBranch)
  }

  @Test
  fun timeDateAndWeekdayReadTheClockInItsZone() {
    assertEquals("2:07 PM|March 5, 2024|Tuesday", expanded("{{time}}|{{date}}|{{weekday}}"))
  }

  @Test
  fun theClockReadsInTheZoneItWasTakenIn() {
    assertEquals("3:07 PM", expanded("{{time}}", clock = ClockReading(fixedMoment.clock.epochMillis, 3_600)))
  }

  @Test
  fun timeTakesAUtcOffsetInHoursOrMinutes() {
    assertEquals("4:07 PM", expanded("{{time::UTC+2}}"))
    assertEquals("4:07 AM", expanded("{{time::UTC-10}}"))
    assertEquals("7:37 PM", expanded("{{time::UTC+330}}"))
  }

  @Test
  fun anOffsetPastADayIsIgnored() {
    assertEquals("2:07 PM", expanded("{{time::UTC+2500}}"))
  }

  @Test
  fun theLegacyTimeOffsetFormReadsLikeTheArgument() {
    assertEquals("Time: 4:07 PM", expanded("Time: {{time_UTC+2}}"))
    assertEquals("Time: 4:07 AM", expanded("Time: {{time_UTC-10}}"))
  }

  @Test
  fun randomPicksOneItemOfAColonList() {
    assertEquals(setOf("red", "green", "blue"), expandedWithSeeds("{{random::red::green::blue}}"))
  }

  @Test
  fun randomPicksOneItemOfACommaListWhereABackslashKeepsAComma() {
    assertEquals(setOf("a,b", "c"), expandedWithSeeds("{{random::a\\,b, c}}"))
    assertEquals(setOf("x", "y"), expandedWithSeeds("{{random x, y}}"))
  }

  @Test
  fun randomOfNothingIsEmpty() {
    assertEquals("[]", expanded("[{{random}}]"))
  }

  @Test
  fun pickIsTheSameForTheSameChatAndText() {
    val text = "Choices: {{pick::red::green::blue}}, {{pick::red::green::blue}}."
    val picks = expandedWithSeeds(text)
    assertEquals(1, picks.size)
    assertTrue(Regex("""Choices: (red|green|blue), (red|green|blue)\.""").matches(picks.single()))
  }

  @Test
  fun rollReadsADiceFormula() {
    assertEquals("Values: 1!", expanded("Values: {{roll 1d1}}!"))
    assertEquals("5", expanded("{{roll::3d1+2}}"))
    assertEquals("1", expanded("{{roll:1}}"))
    assertEquals((1..6).map(Int::toString).toSet(), expandedWithSeeds("{{roll::d6}}"))
  }

  @Test
  fun rollOfSomethingThatIsNotAFormulaIsEmpty() {
    assertEquals("[]", expanded("[{{roll::abc}}]"))
  }

  @Test
  fun newlineWritesOneOrTheCountGiven() {
    assertEquals("Start \n end.", expanded("Start {{newline}} end."))
    assertEquals("a\n\n\nb", expanded("a{{newline::3}}b"))
    assertEquals("{{newline::many}}", expanded("{{newline::many}}"))
  }

  @Test
  fun trimRemovesItselfAndTheNewlinesAroundIt() {
    assertEquals("foobar", expanded("foo\n\n{{trim}}\n\nbar"))
    assertEquals("ABC", expanded("A\n\n{{trim}}\n\nB\n\n{{trim}}\n\nC"))
  }

  @Test
  fun noopIsEmpty() {
    assertEquals("ab", expanded("a{{noop}}b"))
  }

  @Test
  fun commentsAreRemoved() {
    assertEquals("HelloWorld", expanded("Hello{{// comment}}World"))
    assertEquals("AB", expanded("A{{//!@#$%^&*()_+}}B"))
    assertEquals("XY", expanded("X{{//comment with//extra//slashes}}Y"))
    assertEquals("StartEnd", expanded("Start{{// line one\nline two\nline three}}End"))
    assertEquals("AB", expanded("A{{comment::note}}B"))
  }

  @Test
  fun anUnknownMacroStaysAsWrittenWithItsNestedMacrosExpanded() {
    assertEquals("Hi {{mood}} {{hasvar::x}}", expanded("Hi {{mood}} {{hasvar::x}}"))
    assertEquals("Test: {{unknown::\n}}", expanded("Test: {{unknown::{{newline}}}}"))
    assertEquals("Test: {{unknown::my \n example}}", expanded("Test: {{unknown::my {{newline}} example}}"))
  }

  @Test
  fun aMacroGivenArgumentsItDoesNotTakeStaysAsWritten() {
    assertEquals("Start {{char::extra}} end.", expanded("Start {{char::extra}} end."))
    assertEquals("A{{//}}B", expanded("A{{//}}B"))
  }

  @Test
  fun nestedMacrosExpandInsideArguments() {
    assertEquals("Ada", expanded("{{random::{{char}}}}"))
  }

  @Test
  fun outputIsExpandedAgainUpToTenPasses() {
    val looping = ada.copy(description = "x{{description}}")
    assertEquals("x".repeat(10) + "{{description}}", expanded("{{description}}", looping))
  }

  @Test
  fun aPassThatWouldTakeTheWrittenTextPastItsBoundIsDroppedAndExpansionStops() {
    val fourfold = ada.copy(description = "{{description}}".repeat(4))

    assertEquals("{{description}}".repeat(16_384), expanded("{{description}}", fourfold))
  }

  @Test
  fun aFieldThatMultipliesItselfStaysWithinTheBound() {
    val tenfold = ada.copy(description = "{{description}}".repeat(10))

    val expansion = "{{description}}".macroExpansion(context(tenfold))

    assertIs<MacroExpansion.Bounded>(expansion)
    assertTrue(expansion.text.length <= MAX_WRITTEN_CHARS)
  }

  @Test
  fun aLongTextJustUnderTheBoundExpandsCompletely() {
    val long = ada.copy(description = "x".repeat(MAX_WRITTEN_CHARS / 4))

    assertEquals(
      MacroExpansion.Complete("x".repeat(MAX_WRITTEN_CHARS / 4 * 3), placedSummary = false),
      "{{description}}".repeat(3).macroExpansion(context(long)),
    )
  }

  @Test
  fun aLongTextPastTheBoundIsLeftAsTheLastPassThatFitWrote() {
    val long = ada.copy(description = "x".repeat(MAX_WRITTEN_CHARS / 4 + 1))
    val text = "{{description}}".repeat(4)

    assertEquals(MacroExpansion.Bounded(text, placedSummary = false), text.macroExpansion(context(long)))
  }

  @Test
  fun aPassPastTheBoundTakesBackTheVariablesItWrote() {
    val long = ada.copy(description = "x".repeat(MAX_WRITTEN_CHARS / 4 + 1))
    val text = "{{incvar::n}}" + "{{description}}".repeat(4)
    val variables = VariableSession(Variables(chat = mapOf("n" to "1"), global = emptyMap()))

    text.macroExpansion(MacroContext.inChat(long, Pronouns.None, sam, fixedMoment, chatId, variables))

    assertEquals(Variables(chat = mapOf("n" to "1"), global = emptyMap()), variables.current())
  }

  @Test
  fun aPickAfterARandomBranchHoldingAPickIsTheSameEachRequest() {
    val picking = ada.copy(description = "{{pick::a,b,c,d,e,f}}")
    val text = "{{random::{{description}}::x}} {{description}}"

    val trailing = (1L..50L).map { expanded(text, picking, seed = it).substringAfter(" ") }.toSet()

    assertEquals(1, trailing.size)
  }

  @Test
  fun aPickReachedInALaterPassIsTheSameEachRequest() {
    val drawn = ada.copy(description = "{{roll::d100}}|{{pick::a::b::c::d::e::f}}")

    val picks = (1L..50L).map { expanded("{{description}}", drawn, seed = it).substringAfter("|") }.toSet()

    assertEquals(1, picks.size)
  }

  @Test
  fun aTrimInsideAMacroLeftAsWrittenStaysAsWritten() {
    assertEquals("{{unknown::a\n{{trim}}\nb}}", expanded("{{unknown::a\n{{trim}}\nb}}"))
  }

  @Test
  fun aTrimInsideAPickedArgumentTakesEffectWhereTheArgumentLands() {
    assertEquals("ab", expanded("{{random::a\n{{trim}}\nb}}"))
  }

  @Test
  fun newlinesAndDiceBeyondTheirCapsStayAsWritten() {
    assertEquals("{{newline::100001}}", expanded("{{newline::100001}}"))
    assertEquals("{{roll::1001d6}}", expanded("{{roll::1001d6}}"))
  }

  @Test
  fun textWithoutMacrosIsUnchanged() {
    assertEquals("A { brace } and {single} and }} stray", expanded("A { brace } and {single} and }} stray"))
  }
}
