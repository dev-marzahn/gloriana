package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionRead
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.ConnectionTokenFactors
import dev.marzahn.gloriana.logic.connection.api.SecretsCheck
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookTimedStates
import dev.marzahn.gloriana.logic.personas.PersonaPrompts
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.StoredPreset
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.prompt.PromptTarget
import dev.marzahn.gloriana.logic.regexscripts.ChatRegexScripts
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

internal class ReplyMaterial(
  val characterId: Uuid,
  val prompt: PromptSource,
  val preset: Preset,
  val connection: Connection,
  tokenFactor: TokenFactor,
) {
  val target = PromptTarget(connection.fields, tokenFactor)
}

internal sealed interface Preparation {
  class Ready(val material: ReplyMaterial) : Preparation

  class Refused(val result: ReplyStartResult) : Preparation
}

internal class ReplyPreparation(
  private val chats: ChatRepository,
  private val characters: CharacterLookup,
  private val personas: PersonaPrompts,
  private val presets: PresetRepository,
  private val connections: ConnectionRepository,
  private val tokenFactors: ConnectionTokenFactors,
  private val secrets: SecretsCheck,
  private val lorebooks: LorebookRepository,
  private val timedStates: LorebookTimedStates,
  private val regexScripts: ChatRegexScripts,
  private val tags: TagRepository,
) {
  suspend fun prepare(chatId: Uuid): Preparation =
    chats.chat(chatId).first()?.let { prepared(it) } ?: Preparation.Refused(ReplyStartResult.ChatGone)

  private suspend fun prepared(chat: Chat): Preparation {
    val character = chat.characterIds.firstOrNull()?.let { characters.character(it) }
    val persona = personas.persona(chat.personaId)
    val preset = presets.preset(chat.presetId).first()
    val connection = chat.connectionId?.let { connections.read(it) }
    return when {
      character == null -> Preparation.Refused(ReplyStartResult.CharacterGone)
      character !is StoredCharacter.Readable -> Preparation.Refused(ReplyStartResult.CharacterUnreadable)
      persona == null -> Preparation.Refused(ReplyStartResult.PersonaGone)
      preset == null -> Preparation.Refused(ReplyStartResult.PresetGone)
      preset !is StoredPreset.Readable -> Preparation.Refused(ReplyStartResult.PresetUnreadable)
      connection == null -> Preparation.Refused(ReplyStartResult.NoConnection)
      connection == ConnectionRead.Gone -> Preparation.Refused(ReplyStartResult.ConnectionGone)
      connection !is ConnectionRead.Readable -> Preparation.Refused(ReplyStartResult.ConnectionUnreadable)
      else -> withKeysOpen(
        ReplyMaterial(
          character.character.id,
          PromptSource(
            character.character.fields,
            character.character.pronouns,
            persona,
            preset.preset.content,
            lorebooks.lorebooksForChat(chat.id),
            timedStates.of(chat.id),
            chatCast(chat.characterIds),
            regexScripts = regexScripts.forChat(chat.id),
          ),
          preset.preset,
          connection.connection,
          tokenFactors.factor(connection.connection.id) ?: TokenFactor.Neutral,
        ),
      )
    }
  }

  private suspend fun chatCast(characterIds: List<Uuid>): ChatCast = ChatCast.of(
    characterIds = characterIds.toSet(),
    tagNames = characterIds.flatMap { tags.currentTagsOf(LibraryItemKind.Character, it) }.map { it.name },
  )

  private suspend fun withKeysOpen(material: ReplyMaterial): Preparation =
    secrets.refusal(material.connection)
      ?.let { Preparation.Refused(ReplyStartResult.KeysNotReady(material.connection, it)) }
      ?: Preparation.Ready(material)
}
