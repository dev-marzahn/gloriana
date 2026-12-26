package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.personas.PersonaPrompts

class GreetingEjsChecker internal constructor(
  private val characters: CharacterLookup,
  private val personas: PersonaPrompts,
  private val greetings: GreetingRendering,
) {
  suspend fun hasError(template: String, chat: Chat): Boolean {
    val character = chat.characterIds.firstOrNull()
      ?.let { characters.character(it) as? StoredCharacter.Readable }
      ?.character?.fields
      ?: CharacterFields(name = chat.title)
    val persona = personas.persona(chat.personaId)
      ?: PersonaInPrompt(name = "", description = "", pronouns = Pronouns.None)
    return greetings.hasError(template, character, persona, chat.id)
  }
}
