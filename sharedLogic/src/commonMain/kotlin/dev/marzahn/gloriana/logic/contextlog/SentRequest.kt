package dev.marzahn.gloriana.logic.contextlog

import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.promptBudget
import dev.marzahn.gloriana.logic.presets.FilledWith
import dev.marzahn.gloriana.logic.prompt.AssembledPrompt
import dev.marzahn.gloriana.logic.prompt.CountedSection
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.prompt.SectionOrigin
import dev.marzahn.gloriana.logic.prompt.message
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.summed
import io.ktor.http.Url
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val LATEST_MESSAGE_CHARACTERS = 200

internal class SentRequest(
  val chatId: Uuid,
  val kind: RequestKind,
  val sentAt: Instant,
  val connection: ConnectionFields,
  val presetName: String,
  val source: PromptSource,
  val greetingId: Uuid?,
  val prompt: AssembledPrompt,
)

internal fun SentRequest.logged(id: Uuid): ContextLog = ContextLog(
  summary = ContextLogSummary(
    id = id,
    chatId = chatId,
    sentAt = sentAt,
    kind = kind,
    failure = null,
    model = connection.model,
    total = prompt.sent.total,
    latestMessage = latestMessage?.text.orEmpty().take(LATEST_MESSAGE_CHARACTERS),
    latestMessageBy = latestMessage?.by ?: MessageRole.User,
    writesAs = writesAs,
  ),
  host = hostOf(connection.baseUrl),
  budget = connection.promptBudget,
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
  val chatId: Uuid,
  val sentAt: Instant,
  val connection: ConnectionFields,
  val characterName: String,
  val promptText: String,
  val promptTokens: TokenCount,
  val sourceText: String,
  val sourceTokens: TokenCount,
  val regexScripts: List<String> = emptyList(),
  val failedRegexScripts: List<FailedRegexScript> = emptyList(),
)

internal fun SentSummaryRequest.logged(id: Uuid): ContextLog = ContextLog(
  summary = ContextLogSummary(
    id = id,
    chatId = chatId,
    sentAt = sentAt,
    kind = RequestKind.Summarisation,
    failure = null,
    model = connection.model,
    total = listOf(promptTokens, sourceTokens).summed(),
    latestMessage = null,
    latestMessageBy = null,
    writesAs = null,
  ),
  host = hostOf(connection.baseUrl),
  budget = connection.promptBudget,
  characterName = characterName,
  used = UsedLibrary(preset = null, lorebooks = emptyList(), regexScripts = regexScripts),
  sections = listOf(
    LoggedSection(LogOrigin.SummaryPrompt, PromptRole.System, promptText, promptTokens, ejsErrors = emptyList()),
    LoggedSection(LogOrigin.SummarySources, PromptRole.User, sourceText, sourceTokens, ejsErrors = emptyList()),
  ),
  dropped = emptyList(),
  firedEntries = emptyList(),
  failedRegexScripts = failedRegexScripts,
)

internal class SentWritingRequest(
  val chatId: Uuid,
  val sentAt: Instant,
  val connection: ConnectionFields,
  val promptText: String,
  val promptTokens: TokenCount,
  val draftText: String,
  val draftTokens: TokenCount,
)

internal fun SentWritingRequest.logged(id: Uuid): ContextLog = ContextLog(
  summary = ContextLogSummary(
    id = id,
    chatId = chatId,
    sentAt = sentAt,
    kind = RequestKind.ImproveWriting,
    failure = null,
    model = connection.model,
    total = listOf(promptTokens, draftTokens).summed(),
    latestMessage = draftText.take(LATEST_MESSAGE_CHARACTERS),
    latestMessageBy = MessageRole.User,
    writesAs = null,
  ),
  host = hostOf(connection.baseUrl),
  budget = connection.promptBudget,
  characterName = "",
  used = UsedLibrary(preset = null, lorebooks = emptyList(), regexScripts = emptyList()),
  sections = listOf(
    LoggedSection(LogOrigin.WritingPrompt, PromptRole.System, promptText, promptTokens, ejsErrors = emptyList()),
    LoggedSection(LogOrigin.WritingDraft, PromptRole.User, draftText, draftTokens, ejsErrors = emptyList()),
  ),
  dropped = emptyList(),
  firedEntries = emptyList(),
)

private fun hostOf(baseUrl: String): String = try {
  Url(baseUrl).host
} catch (_: IllegalArgumentException) {
  baseUrl
}

private class LatestMessage(val text: String, val by: MessageRole)

private val SentRequest.latestMessage: LatestMessage?
  get() = prompt.sent.sections.asReversed().firstNotNullOfOrNull { counted ->
    counted.message?.let { LatestMessage(counted.section.text, it.by) }
  }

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
