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
    total = prompt.total,
    latestMessage = latestMessage?.text.orEmpty().take(LATEST_MESSAGE_CHARACTERS),
    latestMessageBy = latestMessage?.by ?: MessageRole.User,
    writesAs = writesAs,
  ),
  host = Url(connection.baseUrl).host,
  budget = connection.promptBudget,
  characterName = source.character.name,
  used = UsedLibrary(presetName, lorebooks = prompt.lorebooks, regexScripts = emptyList()),
  sections = prompt.sections.flatMap { logged(it) },
  dropped = prompt.dropped.flatMap { logged(it) },
  firedEntries = prompt.fired.map { FiredLorebookEntry(it.name, it.lorebookName, it.keys) },
  seed = prompt.seed,
  failedLoreKeys = prompt.failedKeys.map { FailedLorebookKey(it.entryName, it.lorebookName, it.key, it.failure) },
)

private class LatestMessage(val text: String, val by: MessageRole)

private val SentRequest.latestMessage: LatestMessage?
  get() = prompt.sections.asReversed().firstNotNullOfOrNull { counted ->
    counted.message?.let { LatestMessage(counted.section.text, it.by) }
  }

private val SentRequest.writesAs: String
  get() = when (kind) {
    RequestKind.Impersonate -> source.persona.name
    RequestKind.Reply, RequestKind.Swipe, RequestKind.Continue -> source.character.name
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
