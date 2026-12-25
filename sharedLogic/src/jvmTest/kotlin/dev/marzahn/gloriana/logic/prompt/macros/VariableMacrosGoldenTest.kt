package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.variables.VariableSession
import dev.marzahn.gloriana.logic.variables.Variables
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val PINNED_RELEASE_OUTPUTS = "/macros/variables-and-if-sillytavern-1.19.1.json"

private val ada = CharacterFields(
  name = "Ada",
  description = "Keeps a lighthouse.",
  personality = "",
  scenario = "Night.",
)

private class GoldenCase(
  val name: String,
  val text: String,
  val before: Variables,
  val output: String,
  val after: Variables,
)

private class Outcome(val output: String, val after: Variables)

private fun goldenCases(): List<GoldenCase> {
  val written = checkNotNull(GoldenCase::class.java.getResourceAsStream(PINNED_RELEASE_OUTPUTS)).use {
    it.readBytes().decodeToString()
  }
  return Json.parseToJsonElement(written).jsonArray.map { element ->
    val case = element.jsonObject
    fun text(key: String) = case.getValue(key).jsonPrimitive.content
    fun variables(chat: String, global: String) =
      Variables(case.getValue(chat).asStrings(), case.getValue(global).asStrings())
    GoldenCase(
      name = text("name"),
      text = text("text"),
      before = variables("chat", "global"),
      output = text("output"),
      after = variables("chatAfter", "globalAfter"),
    )
  }
}

private fun JsonElement.asStrings(): Map<String, String> =
  jsonObject.mapValues { (_, value) -> value.jsonPrimitive.content }

private fun GoldenCase.expandedHere(): Outcome {
  val session = VariableSession(before)
  val context = MacroContext.inChat(
    MacroSpeakers(ada, Pronouns.None, PersonaInPrompt("Sam", "", Pronouns.None)),
    fixedMoment,
    Uuid.parse("0190f7a2-3c4d-7e8f-9a0b-1c2d3e4f5a6b"),
    session,
  )
  return Outcome(text.expandMacros(context), session.current())
}

class VariableMacrosGoldenTest {
  private val cases = goldenCases()

  @Test
  fun eachCaseWritesWhatThePinnedReleaseWrites() {
    val differing = cases.filter { it.expandedHere().output != it.output }
      .map { "${it.name}: expected ${it.output}, got ${it.expandedHere().output}" }

    assertEquals(emptyList(), differing)
  }

  @Test
  fun eachCaseLeavesTheVariablesThePinnedReleaseLeaves() {
    val differing = cases.filter { it.expandedHere().after != it.after }
      .map { "${it.name}: expected ${it.after}, got ${it.expandedHere().after}" }

    assertEquals(emptyList(), differing)
  }

  @Test
  fun everyVariableMacroAndIfHasAGoldenCase() {
    val named = v1Macros.rows.filter { it.meaning is MacroMeaning.Variable || it.meaning == CoreMacro.If }
    val untested = named.map { it.name }.filterNot { name -> cases.any { "{{$name" in it.text } }

    assertTrue(named.isNotEmpty())
    assertEquals(emptyList(), untested)
  }
}
