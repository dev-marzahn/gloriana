package dev.marzahn.gloriana.logic.contextlog

import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.generation.PromptedText
import dev.marzahn.gloriana.logic.presets.FilledWith
import dev.marzahn.gloriana.logic.prompt.AssembledPrompt
import dev.marzahn.gloriana.logic.prompt.CountedSection
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.prompt.SectionOrigin
import dev.marzahn.gloriana.logic.prompt.message
import kotlin.uuid.Uuid

internal class SentRequest(
  val header: RequestHeader,
  val kind: RequestKind,
  val presetName: String,
  val source: PromptSource,
  val greetingId: Uuid?,
  val prompt: AssembledPrompt,
)

internal fun SentRequest.logged(id: Uuid): ContextLog = ContextLog(
  summary = header.summary(id, kind, prompt.sent.total, latestMessage, writesAs),
  host = header.host,
  budget = header.budget,
  characterName = source.character.name,
  used = UsedLibrary(
    presetName,
    lorebooks = prompt.activation.scanned.map { it.lorebook.name },
    regexScripts = source.regexScripts.filterNot { it.disabled }.map { it.scriptName },
  ),
  sections = prompt.sent.sections.flatMap { logged(it) },
  dropped = prompt.sent.dropped.flatMap { logged(it) },
  firedEntries = prompt.activation.fired.map { FiredLorebookEntry(it.name, it.lorebookName, it.keys) },
  seed = prompt.seed,
  failedLoreKeys = prompt.activation.failedKeys.map {
    FailedLorebookKey(it.entryName, it.lorebookName, it.key, it.failure)
  },
  failedRegexScripts = prompt.regexErrors.map { FailedRegexScript(it.scriptName, it.describe()) },
)

internal class SentSummaryRequest(
  val header: RequestHeader,
  val characterName: String,
  val text: PromptedText,
  val regexScripts: List<String>,
  val failedRegexScripts: List<FailedRegexScript>,
)

internal fun SentSummaryRequest.logged(id: Uuid): ContextLog = ContextLog(
  summary = header.summary(id, RequestKind.Summarisation, text.total),
  host = header.host,
  budget = header.budget,
  characterName = characterName,
  used = UsedLibrary(preset = null, lorebooks = emptyList(), regexScripts = regexScripts),
  sections = text.logged(LogOrigin.SummaryPrompt, LogOrigin.SummarySources),
  dropped = emptyList(),
  firedEntries = emptyList(),
  failedRegexScripts = failedRegexScripts,
)

internal class SentWritingRequest(val header: RequestHeader, val text: PromptedText)

internal fun SentWritingRequest.logged(id: Uuid): ContextLog = ContextLog(
  summary = header.summary(
    id,
    RequestKind.ImproveWriting,
    text.total,
    LatestMessage(text.inputText, MessageRole.User),
  ),
  host = header.host,
  budget = header.budget,
  characterName = "",
  used = UsedLibrary(preset = null, lorebooks = emptyList(), regexScripts = emptyList()),
  sections = text.logged(LogOrigin.WritingPrompt, LogOrigin.WritingDraft),
  dropped = emptyList(),
  firedEntries = emptyList(),
)

private val SentRequest.latestMessage: LatestMessage
  get() = prompt.sent.sections.asReversed().firstNotNullOfOrNull { counted ->
    counted.message?.let { LatestMessage(counted.section.text, it.by) }
  } ?: LatestMessage("", MessageRole.User)

private val SentRequest.writesAs: String
  get() = when (kind) {
    RequestKind.Impersonate -> source.persona.name
    RequestKind.Reply, RequestKind.Swipe, RequestKind.Continue -> source.character.name
    RequestKind.Summarisation, RequestKind.ImproveWriting -> ""
  }

private fun SentRequest.logged(counted: CountedSection): List<LoggedSection> = when (counted) {
  is CountedSection.Single ->
    listOf(
      LoggedSection(
        origin(counted.origin),
        counted.section.role,
        counted.section.spoken,
        counted.count,
        counted.ejsErrors,
      ),
    )
  is CountedSection.Merged -> counted.parts.map { part ->
    LoggedSection(origin(part.origin), counted.section.role, part.text, part.count, part.ejsErrors)
  }
}

private fun SentRequest.origin(origin: SectionOrigin): LogOrigin = when (origin) {
  is SectionOrigin.Entry -> entryOrigin(origin)
  is SectionOrigin.Message -> if (origin.id == greetingId) LogOrigin.Greeting else LogOrigin.Message
  SectionOrigin.NewChat -> LogOrigin.NewChat
  SectionOrigin.OpeningTurn -> LogOrigin.OpeningTurn
  SectionOrigin.ExampleMessages -> LogOrigin.Character(CharacterPart.ExampleMessages)
  SectionOrigin.CharacterNote -> LogOrigin.Character(CharacterPart.CharacterNote)
  is SectionOrigin.Wrapper -> LogOrigin.Wrapper(origin.prompt)
  is SectionOrigin.Lorebook -> LogOrigin.Lorebook(origin.name)
  is SectionOrigin.MarkedLore -> LogOrigin.MarkedLore(origin.marker, origin.entry)
}

private fun SentRequest.entryOrigin(entry: SectionOrigin.Entry): LogOrigin = when (entry.filledWith) {
  FilledWith.PersonaDescription -> LogOrigin.Persona(source.persona.name)
  FilledWith.CharacterDescription -> LogOrigin.Character(CharacterPart.Description)
  FilledWith.CharacterPersonality -> LogOrigin.Character(CharacterPart.Personality)
  FilledWith.Scenario -> LogOrigin.Character(CharacterPart.Scenario)
  FilledWith.ExampleMessages -> LogOrigin.Character(CharacterPart.ExampleMessages)
  FilledWith.ChatMessages, FilledWith.LorebookEntries, null -> LogOrigin.PresetEntry(entry.name)
}
