package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.connection.promptBudget
import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.activation.FiredEntry
import dev.marzahn.gloriana.logic.lorebook.activation.LoreBudget
import dev.marzahn.gloriana.logic.lorebook.activation.LoreScan
import dev.marzahn.gloriana.logic.lorebook.activation.LorebookActivation
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.FilledWith
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros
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
  val lorebooks: List<AppliedLorebook>,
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

  data class Lorebook(val name: String) : SectionOrigin

  data object OpeningTurn : SectionOrigin

  data class Wrapper(val prompt: WrapperPrompt) : SectionOrigin
}

internal class SectionPart(val origin: SectionOrigin, val text: String)

internal sealed interface AssembledSection {
  val section: PromptSection

  class Single(override val section: PromptSection, val origin: SectionOrigin) : AssembledSection

  class Merged(override val section: PromptSection, val parts: List<SectionPart>) : AssembledSection

  val partsInIt: List<SectionPart>
    get() = when (this) {
      is Single -> listOf(SectionPart(origin, section.text))
      is Merged -> parts
    }

  companion object {
    fun of(section: PromptSection, parts: List<SectionPart>): AssembledSection =
      parts.singleOrNull()?.let { Single(section, it.origin) } ?: Merged(section, parts)
  }
}

class CountedPart(val origin: SectionOrigin, val text: String, val count: TokenCount)

sealed interface CountedSection {
  val section: PromptSection
  val count: TokenCount

  class Single(
    override val section: PromptSection,
    val origin: SectionOrigin,
    override val count: TokenCount,
  ) : CountedSection

  class Merged(
    override val section: PromptSection,
    val parts: List<CountedPart>,
    override val count: TokenCount,
  ) : CountedSection
}

val CountedSection.message: SectionOrigin.Message?
  get() = (this as? CountedSection.Single)?.origin as? SectionOrigin.Message

internal class SentSections(
  val sections: List<CountedSection>,
  val dropped: List<CountedSection>,
  val total: TokenCount,
)

class AssembledPrompt(
  val sections: List<CountedSection>,
  val dropped: List<CountedSection>,
  val total: TokenCount,
  val writes: AssemblyWrites,
  val lorebooks: List<String>,
  val fired: List<FiredEntry>,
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
    val macros = source.macroContext(moment, chatId, session)
    val expand: (String) -> String = { it.expandMacros(macros) }
    val budget = LoreBudget.shareOf(target.connection.promptBudget) { text ->
      counter.count(text, target.connection.model, target.factor).tokens
    }
    val scan = LoreScan.of(messages, source.character, source.persona, expand)
    val activation = LorebookActivation.activate(scan, source.lorebooks, ask.generationType, budget, expand)
    val sent = withinBudget(place(gather(source, messages, ask, macros, activation.fired)), target, counter)
    return AssembledPrompt(
      sections = sent.sections,
      dropped = sent.dropped,
      total = sent.total,
      writes = AssemblyWrites(session.changes()),
      lorebooks = activation.scanned.map { it.lorebook.name },
      fired = activation.fired,
    )
  }
}
