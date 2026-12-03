package dev.marzahn.gloriana.logic.shortcuts

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.prompt.macros.CoreMacro
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.MacroMeaning
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.logic.prompt.macros.VariableOperation
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros
import dev.marzahn.gloriana.logic.prompt.macros.fixedMoment
import dev.marzahn.gloriana.logic.prompt.macros.v1Macros
import dev.marzahn.gloriana.logic.variables.VariableScope
import dev.marzahn.gloriana.logic.variables.VariableSession
import dev.marzahn.gloriana.logic.variables.Variables
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

private val context = MacroContext.inChat(
  CharacterFields(name = "Ada"),
  Pronouns.None,
  PersonaInPrompt("Sam", "", Pronouns.None),
  fixedMoment,
  Uuid.parse("0190f7a2-3c4d-7e8f-9a0b-1c2d3e4f5a6b"),
  VariableSession(Variables.None),
)

class InsertableMacroTest {
  @Test
  fun theHelperListsEveryMacroOfTheTableInItsOrder() {
    assertEquals(v1Macros.rows.map { it.name }, insertableMacros.map { it.name })
  }

  @Test
  fun aMacroWithoutArgumentsIsInsertedAsWritten() {
    assertEquals("{{char}}", insertableMacros.single { it.name == "char" }.written)
  }

  @Test
  fun everyInsertedMacroIsOneTheTableExpands() {
    val keptAsWritten = insertableMacros
      .filter { macro -> macro.written.expandMacros(context) == macro.written }
      .map { it.written }

    assertEquals(emptyList(), keptAsWritten)
    assertEquals("{{roll:1d6}}", insertableMacros.single { it.name == "roll" }.written)
  }

  @Test
  fun everyCoreMacroIsListedOnce() {
    assertEquals(CoreMacro.entries, insertableMacros.map { it.meaning }.filterIsInstance<CoreMacro>())
  }

  @Test
  fun everyVariableMacroIsMeantAsItsOperationAndScope() {
    val variables = insertableMacros.map { it.meaning }.filterIsInstance<MacroMeaning.Variable>()

    assertEquals(VariableOperation.entries.size * VariableScope.entries.size, variables.toSet().size)
    assertEquals(
      MacroMeaning.Variable(VariableOperation.Increment, VariableScope.Global),
      insertableMacros.single { it.name == "incglobalvar" }.meaning,
    )
    assertEquals("{{setvar::name::value}}", insertableMacros.single { it.name == "setvar" }.written)
    assertEquals("{{if .flag}}…{{else}}…{{/if}}", insertableMacros.single { it.name == "if" }.written)
  }

  @Test
  fun everyPronounMacroIsMeantAsItsOwnerFormAndCase() {
    val pronouns = insertableMacros.map { it.meaning }.filterIsInstance<MacroMeaning.Pronoun>()

    assertEquals(PronounForm.entries.size * PronounOwner.entries.size * 2, pronouns.toSet().size)
    assertEquals(
      MacroMeaning.Pronoun(PronounOwner.Character, PronounForm.Subjective, capitalised = true),
      insertableMacros.single { it.name == "Char_sub" }.meaning,
    )
    assertEquals(CoreMacro.CharacterName, insertableMacros.single { it.name == "char" }.meaning)
  }
}
