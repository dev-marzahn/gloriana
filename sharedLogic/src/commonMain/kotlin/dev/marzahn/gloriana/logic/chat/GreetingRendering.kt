package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.prompt.macros.MacroSpeakers
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros
import dev.marzahn.gloriana.logic.template.ejs.EjsContext
import dev.marzahn.gloriana.logic.template.ejs.EjsRenderer
import dev.marzahn.gloriana.logic.template.ejs.EjsResult
import dev.marzahn.gloriana.logic.variables.VariableChange
import dev.marzahn.gloriana.logic.variables.VariableRepository
import dev.marzahn.gloriana.logic.variables.VariableSession
import kotlin.uuid.Uuid

internal class RenderedGreeting(val text: String?, val variableChanges: List<VariableChange>)

internal class GreetingRendering(
  private val storedVariables: VariableRepository,
  private val moments: MacroMoments,
  private val ejs: EjsRenderer,
) {
  suspend fun render(greeting: String, character: Character, persona: PersonaInPrompt, chatId: Uuid): RenderedGreeting {
    val moment = moments.now()
    val variables = VariableSession(storedVariables.inChat(chatId))
    val macros = MacroContext.inChat(MacroSpeakers.of(character, persona), moment, chatId, variables)
    val rendered = ejs.forGeneration(ejsContext(character.fields, persona, chatId, moment))
      .use { it.render(greeting, variables.current()) }
    val text = when (rendered) {
      is EjsResult.Rendered -> {
        rendered.writes.forEach { variables[it.scope].applied(it) }
        rendered.text.expandMacros(macros)
      }
      is EjsResult.Failed -> greeting
    }
    return RenderedGreeting(text.ifBlank { null }, variables.changes())
  }

  suspend fun hasError(template: String, character: CharacterFields, persona: PersonaInPrompt, chatId: Uuid): Boolean =
    ejs.hasError(template, ejsContext(character, persona, chatId, moments.now()), storedVariables.inChat(chatId))

  private fun ejsContext(character: CharacterFields, persona: PersonaInPrompt, chatId: Uuid, moment: MacroMoment) =
    EjsContext(character, persona, chatId, emptyList(), emptyList(), moment)
}
