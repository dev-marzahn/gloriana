package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import kotlin.uuid.Uuid

class PromptSource(
  val character: CharacterFields,
  val characterPronouns: Pronouns,
  val persona: PersonaInPrompt,
  val preset: PresetContent,
) {
  fun macroContext(moment: MacroMoment, chatId: Uuid): MacroContext =
    MacroContext.inChat(character, characterPronouns, persona, moment, chatId)
}

sealed interface SectionOrigin {
  data class Entry(val identifier: String) : SectionOrigin

  data class Message(val id: Uuid) : SectionOrigin

  data object NewChat : SectionOrigin

  data object ExampleMessages : SectionOrigin

  data object CharacterNote : SectionOrigin
}

class AssembledSection(val section: PromptSection, val origin: SectionOrigin)

class AssembledPrompt(val sections: List<AssembledSection>) {
  val promptSections: List<PromptSection> get() = sections.map { it.section }
}

fun assemblePrompt(
  source: PromptSource,
  messages: List<ChatMessage>,
  moment: MacroMoment,
  chatId: Uuid,
): AssembledPrompt = AssembledPrompt(place(gather(source, messages, source.macroContext(moment, chatId))))
