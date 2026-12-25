package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookTimedStates
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.regexscripts.ChatRegexScripts
import dev.marzahn.gloriana.logic.tags.TagRepository
import kotlin.uuid.Uuid

internal class ChatPromptSources(
  private val lorebooks: LorebookRepository,
  private val timedStates: LorebookTimedStates,
  private val regexScripts: ChatRegexScripts,
  private val tags: TagRepository,
) {
  suspend fun of(chat: Chat, character: Character, persona: PersonaInPrompt, preset: PresetContent) = PromptSource(
    character.fields,
    character.pronouns,
    persona,
    preset,
    lorebooks.lorebooksForChat(chat.id),
    timedStates.of(chat.id),
    chatCast(chat.characterIds),
    regexScripts = regexScripts.forChat(chat.id),
  )

  private suspend fun chatCast(characterIds: List<Uuid>): ChatCast = ChatCast.of(
    characterIds = characterIds.toSet(),
    tagNames = characterIds.flatMap { tags.currentTagsOf(LibraryItemKind.Character, it) }.map { it.name },
  )
}
