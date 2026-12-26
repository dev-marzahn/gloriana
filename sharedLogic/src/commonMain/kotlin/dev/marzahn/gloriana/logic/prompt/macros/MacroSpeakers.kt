package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt

class MacroSpeakers(
  val character: CharacterFields,
  val characterPronouns: Pronouns,
  val persona: PersonaInPrompt,
) {
  companion object {
    private val UnnamedCharacter = CharacterFields("Character")
    private val UnnamedPersona = PersonaInPrompt("User", description = "", Pronouns.None)

    fun of(character: Character?, persona: PersonaInPrompt?): MacroSpeakers = MacroSpeakers(
      character?.fields ?: UnnamedCharacter,
      character?.pronouns ?: Pronouns.None,
      persona ?: UnnamedPersona,
    )
  }
}
