package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.personas.PersonaPrompts
import dev.marzahn.gloriana.logic.prompt.macros.MacroSpeakers
import kotlin.uuid.Uuid

internal const val SOURCE_JOIN = "\n\n"

internal class SummarySpeakers(persona: PersonaInPrompt?, val character: Character?) {
  private val named = MacroSpeakers.of(character, persona)
  val personaName: String get() = named.persona.name
  val characterName: String get() = named.character.name
}

internal class SummaryTranscripts(
  private val characters: CharacterLookup,
  private val personas: PersonaPrompts,
) {
  suspend fun speakers(chat: Chat): SummarySpeakers = SummarySpeakers(
    persona = personas.persona(chat.personaId),
    character = chat.characterIds.firstOrNull()?.let { readableCharacter(it) },
  )

  suspend fun formatMessages(speakers: SummarySpeakers, messages: List<ChatMessage>): String {
    val characterNames = mutableMapOf<Uuid, String>()
    speakers.character?.let { characterNames[it.id] = it.fields.name }
    return messages.map { message ->
      val speaker = when (message.role) {
        MessageRole.User -> speakers.personaName
        MessageRole.Character -> message.speakingCharacterId?.let { id ->
          characterNames.getOrPut(id) { readableCharacter(id)?.fields?.name ?: speakers.characterName }
        } ?: speakers.characterName
      }
      "$speaker: ${message.shown.text}"
    }.joinToString(SOURCE_JOIN)
  }

  private suspend fun readableCharacter(id: Uuid): Character? =
    (characters.character(id) as? StoredCharacter.Readable)?.character
}
