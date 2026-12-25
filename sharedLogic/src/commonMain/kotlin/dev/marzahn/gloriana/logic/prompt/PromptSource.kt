package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.connection.promptBudget
import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.lorebook.LorebookTimedState
import dev.marzahn.gloriana.logic.lorebook.activation.FailedKey
import dev.marzahn.gloriana.logic.lorebook.activation.FiredEntry
import dev.marzahn.gloriana.logic.lorebook.activation.LoreBudget
import dev.marzahn.gloriana.logic.lorebook.activation.LoreScan
import dev.marzahn.gloriana.logic.lorebook.activation.LoreTurn
import dev.marzahn.gloriana.logic.lorebook.activation.LorebookActivation
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.FilledWith
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.MacroMoment
import dev.marzahn.gloriana.logic.prompt.macros.MacroSpeakers
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptError
import dev.marzahn.gloriana.logic.regexscripts.runPromptRegex
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.summary.Snippet
import dev.marzahn.gloriana.logic.summary.SummarySnapshot
import dev.marzahn.gloriana.logic.summary.VerbatimWindow
import dev.marzahn.gloriana.logic.template.ejs.EjsContext
import dev.marzahn.gloriana.logic.template.ejs.EjsError
import dev.marzahn.gloriana.logic.template.ejs.EjsRenderer
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.TokenCounter
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import dev.marzahn.gloriana.logic.variables.VariableSession
import dev.marzahn.gloriana.logic.variables.Variables
import kotlin.uuid.Uuid

class PromptSummary(
  val snippets: List<Snippet> = emptyList(),
  val lastCoveredPosition: Long? = null,
) {
  val text: String = snippets.map(Snippet::text).filter(String::isNotBlank).joinToString("\n\n")

  val hasSummary: Boolean get() = text.isNotEmpty()

  companion object {
    val None = PromptSummary()

    fun from(snapshot: SummarySnapshot): PromptSummary = PromptSummary(snapshot.snippets, snapshot.lastCoveredPosition)
  }
}

data class PromptSource(
  val character: CharacterFields,
  val characterPronouns: Pronouns,
  val persona: PersonaInPrompt,
  val preset: PresetContent,
  val lorebooks: List<AppliedLorebook>,
  val timedStates: List<LorebookTimedState> = emptyList(),
  val cast: ChatCast,
  val summary: PromptSummary = PromptSummary.None,
  val regexScripts: List<RegexScript> = emptyList(),
) {
  fun macroContext(moment: MacroMoment, chatId: Uuid, variables: VariableSession): MacroContext =
    MacroContext.inChat(
      MacroSpeakers(character, characterPronouns, persona),
      moment,
      chatId,
      variables,
      summary.text,
    )
}

sealed interface SectionOrigin {
  data class Entry(val name: String, val filledWith: FilledWith?) : SectionOrigin

  data class Message(val id: Uuid, val by: MessageRole) : SectionOrigin

  data object NewChat : SectionOrigin

  data object ExampleMessages : SectionOrigin

  data object CharacterNote : SectionOrigin

  data class Lorebook(val name: String) : SectionOrigin

  data class MarkedLore(val marker: String, val entry: String) : SectionOrigin

  data object OpeningTurn : SectionOrigin

  data class Wrapper(val prompt: WrapperPrompt) : SectionOrigin
}

internal class SectionPart(
  val origin: SectionOrigin,
  val text: String,
  val ejsErrors: List<EjsError>,
  val placesSummary: Boolean,
)

internal sealed interface AssembledSection {
  val section: PromptSection
  val placesSummary: Boolean

  class Single(
    override val section: PromptSection,
    val origin: SectionOrigin,
    val ejsErrors: List<EjsError>,
    override val placesSummary: Boolean,
  ) : AssembledSection

  class Merged(override val section: PromptSection, val parts: List<SectionPart>) : AssembledSection {
    override val placesSummary: Boolean get() = parts.any { it.placesSummary }
  }

  val partsInIt: List<SectionPart>
    get() = when (this) {
      is Single -> listOf(SectionPart(origin, section.text, ejsErrors, placesSummary))
      is Merged -> parts
    }

  companion object {
    fun of(section: PromptSection, parts: List<SectionPart>): AssembledSection =
      parts.singleOrNull()?.let { Single(section, it.origin, it.ejsErrors, it.placesSummary) } ?: Merged(section, parts)
  }
}

class CountedPart(val origin: SectionOrigin, val text: String, val count: TokenCount, val ejsErrors: List<EjsError>)

sealed interface CountedSection {
  val section: PromptSection
  val count: TokenCount

  class Single(
    override val section: PromptSection,
    val origin: SectionOrigin,
    override val count: TokenCount,
    val ejsErrors: List<EjsError>,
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
  val seed: Long,
  val failedKeys: List<FailedKey>,
  val summaryLeftOut: Boolean = false,
  val regexErrors: List<RegexScriptError> = emptyList(),
) {
  val promptSections: List<PromptSection> get() = sections.map { it.section }
}

class ChatInPrompt(val id: Uuid, val messages: List<ChatMessage>, val variables: Variables)

class PromptTarget(val connection: ConnectionFields, val factor: TokenFactor)

class PromptAssembly(private val counter: TokenCounter, private val ejs: EjsRenderer) {
  suspend fun assemble(
    source: PromptSource,
    chat: ChatInPrompt,
    ask: PromptAsk,
    moment: MacroMoment,
    target: PromptTarget,
  ): AssembledPrompt {
    val verbatim = VerbatimWindow.of(chat.messages, source.summary.lastCoveredPosition).messages
    val session = VariableSession(chat.variables)
    val macros = source.macroContext(moment, chat.id, session)
    val context = EjsContext(source.character, source.persona, chat.id, verbatim, source.lorebooks, moment)
    val budget = LoreBudget.shareOf(target.connection.promptBudget) { text ->
      counter.count(text, target.connection.model, target.factor).tokens
    }
    val (activation, gathering, regexErrors) = ejs.forGeneration(context).use { generation ->
      val rendering = FieldRendering(source, generation, session, macros)
      val scan = LoreScan.of(verbatim, source.character, source.persona) { rendering.scanned(it).text }
      val turn = LoreTurn.of(
        chat.messages,
        ask.generationType,
        moment.seed,
        source.timedStates,
        source.cast,
      )
      val lore =
        LorebookActivation(expandKey = { it.expandMacros(macros) }, regex = generation::regex, render = rendering)
      val activation = lore.activate(scan, source.lorebooks, budget, turn)
      val regexed = runPromptRegex(source.regexScripts, verbatim, activation.fired, macros, generation::regexMatches)
      Triple(activation, gather(source, regexed.messages, ask, rendering, regexed.fired), regexed.errors)
    }
    val placed = place(gathering)
    val sent = withinBudget(placed, target, counter)
    return AssembledPrompt(
      sections = sent.sections,
      dropped = sent.dropped,
      total = sent.total,
      writes = AssemblyWrites(session.changes(), activation.timedWrites),
      lorebooks = activation.scanned.map { it.lorebook.name },
      fired = activation.fired,
      seed = moment.seed,
      failedKeys = activation.failedKeys,
      summaryLeftOut = source.summary.hasSummary && placed.none { it.placesSummary },
      regexErrors = regexErrors,
    )
  }
}
