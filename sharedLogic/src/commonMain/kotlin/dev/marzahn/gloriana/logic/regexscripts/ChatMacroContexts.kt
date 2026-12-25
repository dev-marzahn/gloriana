package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.personas.PersonaPrompts
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoments
import dev.marzahn.gloriana.logic.prompt.macros.MacroSpeakers
import dev.marzahn.gloriana.logic.variables.VariableRepository
import dev.marzahn.gloriana.logic.variables.VariableSession
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

internal data class ChatMacroSnapshot(
  val context: MacroContext,
  val fingerprint: Int,
)

internal class ChatMacroContexts(
  private val chats: ChatRepository,
  private val characters: CharacterLookup,
  private val personas: PersonaPrompts,
  private val moments: MacroMoments,
  private val variables: VariableRepository,
) {
  suspend fun snapshot(chatId: Uuid, chat: Chat? = null): ChatMacroSnapshot {
    val resolvedChat = chat ?: chats.chat(chatId).first()
    val character = resolvedChat?.characterIds?.firstOrNull()
      ?.let { characters.character(it) as? StoredCharacter.Readable }
      ?.character
    val persona = resolvedChat?.let { personas.persona(it.personaId) }
    val storedVariables = variables.inChat(chatId)
    val context = MacroContext.inChat(
      speakers = MacroSpeakers.of(character, persona),
      moment = moments.now(),
      chatId = chatId,
      variables = VariableSession(storedVariables),
    )
    val fingerprint = listOf(
      character?.fields?.name,
      persona?.name,
      storedVariables.chat,
      storedVariables.global,
    ).hashCode()
    return ChatMacroSnapshot(context, fingerprint)
  }
}
