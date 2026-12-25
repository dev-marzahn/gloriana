package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.personas.PersonaPrompts
import dev.marzahn.gloriana.logic.presets.PresetLookup
import dev.marzahn.gloriana.logic.variables.VariableChange
import kotlin.uuid.Uuid

internal sealed interface ChatOpening {
  data class Refused(val result: StartChatResult) : ChatOpening

  data class Ready(
    val title: String,
    val greeting: String?,
    val variableChanges: List<VariableChange>,
  ) : ChatOpening
}

internal class ChatOpenings(
  private val characters: CharacterLookup,
  private val personas: PersonaPrompts,
  private val presets: PresetLookup,
  private val connections: ConnectionLookup,
  private val greetings: GreetingRendering,
) {
  suspend fun refusal(chat: NewChat): StartChatResult? = (validate(chat) as? ValidatedOpening.Refused)?.result

  suspend fun opening(chat: NewChat, chatId: Uuid): ChatOpening = when (val validated = validate(chat)) {
    is ValidatedOpening.Refused -> ChatOpening.Refused(validated.result)
    is ValidatedOpening.Valid -> {
      val greeting = greetings.render(validated.greeting, validated.character, validated.persona, chatId)
      ChatOpening.Ready(
        title = validated.character.fields.name,
        greeting = greeting.text,
        variableChanges = greeting.variableChanges,
      )
    }
  }

  private suspend fun validate(chat: NewChat): ValidatedOpening {
    val stored = characters.character(chat.characterId)
    val character = (stored as? StoredCharacter.Readable)?.character
    val persona = personas.persona(chat.personaId)
    val greeting = character?.greeting(chat.greeting)
    return when {
      stored == null -> ValidatedOpening.Refused(StartChatResult.CharacterGone)
      character == null -> ValidatedOpening.Refused(StartChatResult.CharacterUnreadable)
      persona == null -> ValidatedOpening.Refused(StartChatResult.PersonaGone)
      greeting == null -> ValidatedOpening.Refused(StartChatResult.GreetingGone)
      !presets.exists(chat.presetId) -> ValidatedOpening.Refused(StartChatResult.PresetGone)
      chat.connectionId != null && !connections.exists(chat.connectionId) ->
        ValidatedOpening.Refused(StartChatResult.ConnectionGone)
      else -> ValidatedOpening.Valid(character, persona, greeting)
    }
  }
}

private sealed interface ValidatedOpening {
  data class Refused(val result: StartChatResult) : ValidatedOpening

  data class Valid(
    val character: Character,
    val persona: PersonaInPrompt,
    val greeting: String,
  ) : ValidatedOpening
}

private fun Character.greeting(greeting: Greeting): String? = when (greeting) {
  Greeting.First -> fields.firstMessage
  is Greeting.Alternate -> fields.alternateGreetings.getOrNull(greeting.index)
}
