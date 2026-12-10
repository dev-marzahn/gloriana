package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.personas.PersonaPrompts
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.template.ejs.EjsContext
import dev.marzahn.gloriana.logic.template.ejs.EjsRenderer
import dev.marzahn.gloriana.logic.variables.VariableRepository

class GreetingEjsChecker internal constructor(
  private val characters: CharacterLookup,
  private val personas: PersonaPrompts,
  private val variables: VariableRepository,
  private val moments: MacroMoments,
  private val ejs: EjsRenderer,
) {
  suspend fun hasError(template: String, chat: Chat): Boolean {
    val character = chat.characterIds.firstOrNull()
      ?.let { characters.character(it) as? StoredCharacter.Readable }
      ?.character?.fields
      ?: CharacterFields(name = chat.title)
    val persona = personas.persona(chat.personaId)
      ?: PersonaInPrompt(name = "", description = "", pronouns = Pronouns.None)
    val context = EjsContext(character, persona, chat.id, emptyList(), emptyList(), moments.now())
    return ejs.hasError(template, context, variables.inChat(chat.id))
  }
}
