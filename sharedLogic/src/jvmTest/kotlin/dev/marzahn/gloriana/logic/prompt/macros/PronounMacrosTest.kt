package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.variables.VariableSession
import dev.marzahn.gloriana.logic.variables.Variables
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

private val characterPronouns = Pronouns("she", "her", "her", "hers", "herself")
private val personaPronouns = Pronouns("xe", "xem", "xyr", "xyrs", "xemself")

private fun expanded(text: String, character: Pronouns = characterPronouns, persona: Pronouns = personaPronouns) =
  text.expandMacros(
    MacroContext.inChat(
      MacroSpeakers(CharacterFields(name = "Ada"), character, PersonaInPrompt("Sam", "", persona)),
      fixedMoment,
      Uuid.parse("0190f7a2-3c4d-7e8f-9a0b-1c2d3e4f5a6b"),
      VariableSession(Variables.None),
    ),
  )

class PronounMacrosTest {
  @Test
  fun janitorNamesReadThePersonasPronouns() {
    assertEquals("xe|xem|xyr|xyrs|xemself", expanded("{{sub}}|{{obj}}|{{poss}}|{{poss_p}}|{{ref}}"))
  }

  @Test
  fun charFormsReadTheSpeakingCharactersPronouns() {
    assertEquals(
      "she|her|her|hers|herself",
      expanded("{{char_sub}}|{{char_obj}}|{{char_poss}}|{{char_poss_p}}|{{char_ref}}"),
    )
  }

  @Test
  fun capitalisedNamesCapitaliseTheFirstLetter() {
    assertEquals("Xe|Xem|Xyr|Xyrs|Xemself", expanded("{{Sub}}|{{Obj}}|{{Poss}}|{{Poss_p}}|{{Ref}}"))
    assertEquals(
      "She|Her|Her|Hers|Herself",
      expanded("{{Char_sub}}|{{Char_obj}}|{{Char_poss}}|{{Char_poss_p}}|{{Char_ref}}"),
    )
    assertEquals(
      "She|Her|Her|Hers|Herself",
      expanded("{{char_Sub}}|{{char_Obj}}|{{char_Poss}}|{{char_Poss_p}}|{{char_Ref}}"),
    )
  }

  @Test
  fun capitalisedFormsAreWrittenWithTheFormCapitalisedAfterThePrefix() {
    assertEquals(
      listOf("{{Sub}}", "{{char_Sub}}", "{{char_poss_p}}", "{{char_Poss_p}}"),
      listOf(
        MacroMeaning.Pronoun(PronounOwner.Persona, PronounForm.Subjective, PronounCase.Capitalised),
        MacroMeaning.Pronoun(PronounOwner.Character, PronounForm.Subjective, PronounCase.Capitalised),
        MacroMeaning.Pronoun(PronounOwner.Character, PronounForm.PossessivePronoun, PronounCase.AsWritten),
        MacroMeaning.Pronoun(PronounOwner.Character, PronounForm.PossessivePronoun, PronounCase.Capitalised),
      ).map { it.example.written },
    )
  }

  @Test
  fun sillyTavernNamesAreAliasesOfThePersonasForms() {
    assertEquals(
      "xe|xem|xyr|xyrs|xemself",
      expanded(
        "{{pronounSubjective}}|{{pronounObjective}}|{{pronounPosDet}}|{{pronounPosPro}}|{{pronounReflexive}}",
      ),
    )
    assertEquals(
      "Xe|Xem|Xyr|Xyrs|Xemself",
      expanded(
        "{{pronounSubjectiveCap}}|{{pronounObjectiveCap}}|{{pronounPosDetCap}}|{{pronounPosProCap}}|" +
          "{{pronounReflexiveCap}}",
      ),
    )
  }

  @Test
  fun aFormThatIsNotSetExpandsToNothing() {
    assertEquals("[]|[]", expanded("[{{sub}}]|[{{Char_ref}}]", character = Pronouns.None, persona = Pronouns.None))
  }

  @Test
  fun anotherCaseOfAPronounNameStaysAsWritten() {
    assertEquals("{{SUB}} {{CHAR_SUB}}", expanded("{{SUB}} {{CHAR_SUB}}"))
  }
}
