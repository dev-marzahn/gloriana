package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.FilledWith
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import dev.marzahn.gloriana.logic.variables.VariableSession
import dev.marzahn.gloriana.logic.variables.Variables
import kotlin.uuid.Uuid

class PromptSource(
  val character: CharacterFields,
  val characterPronouns: Pronouns,
  val persona: PersonaInPrompt,
  val preset: PresetContent,
) {
  fun macroContext(moment: MacroMoment, chatId: Uuid, variables: VariableSession): MacroContext =
    MacroContext.inChat(character, characterPronouns, persona, moment, chatId, variables)
}

sealed interface SectionOrigin {
  data class Entry(val name: String, val filledWith: FilledWith?) : SectionOrigin

  data class Message(val id: Uuid, val by: MessageRole) : SectionOrigin

  data object NewChat : SectionOrigin

  data object ExampleMessages : SectionOrigin

  data object CharacterNote : SectionOrigin

  data object OpeningTurn : SectionOrigin

  data class Wrapper(val prompt: WrapperPrompt) : SectionOrigin
}

internal class AssembledSection(val section: PromptSection, val origin: SectionOrigin)

class CountedSection(val section: PromptSection, val origin: SectionOrigin, val count: TokenCount)

class AssembledPrompt(
  val sections: List<CountedSection>,
  val dropped: List<CountedSection>,
  val total: TokenCount,
  val writes: AssemblyWrites,
) {
  val promptSections: List<PromptSection> get() = sections.map { it.section }
}

class PromptTarget(val connection: ConnectionFields, val factor: TokenFactor)

class PromptAssembly(private val counter: TokenCounter) {
  suspend fun assemble(
    source: PromptSource,
    messages: List<ChatMessage>,
    ask: PromptAsk,
    moment: MacroMoment,
    chatId: Uuid,
    target: PromptTarget,
    variables: Variables,
  ): AssembledPrompt {
    val session = VariableSession(variables)
    val placed = place(gather(source, messages, ask, source.macroContext(moment, chatId, session)))
    return withinBudget(placed, target, counter, AssemblyWrites(session.changes()))
  }
}
