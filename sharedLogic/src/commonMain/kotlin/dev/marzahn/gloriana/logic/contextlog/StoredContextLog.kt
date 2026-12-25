package dev.marzahn.gloriana.logic.contextlog

import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.storage.StoredJson
import dev.marzahn.gloriana.logic.template.ejs.EjsError
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
private sealed interface StoredOrigin {
  @Serializable
  sealed interface Placed : StoredOrigin

  @Serializable
  @SerialName("presetEntry")
  class PresetEntry(val name: String) : Placed

  @Serializable
  @SerialName("newChat")
  data object NewChat : Placed

  @Serializable
  @SerialName("openingTurn")
  data object OpeningTurn : Placed

  @Serializable
  @SerialName("character")
  class Character(val part: CharacterPart) : Placed

  @Serializable
  @SerialName("persona")
  class Persona(val name: String) : Placed

  @Serializable
  @SerialName("wrapper")
  class Wrapper(val prompt: WrapperPrompt) : Placed

  @Serializable
  @SerialName("lorebook")
  class Lorebook(val name: String) : Placed

  @Serializable
  @SerialName("markedLore")
  class MarkedLore(val marker: String, val entry: String) : Placed

  @Serializable
  @SerialName("summaryPrompt")
  data object SummaryPrompt : Placed

  @Serializable
  @SerialName("summarySources")
  data object SummarySources : Placed

  @Serializable
  @SerialName("writingPrompt")
  data object WritingPrompt : Placed

  @Serializable
  @SerialName("writingDraft")
  data object WritingDraft : Placed

  @Serializable
  @SerialName("message")
  data object Message : StoredOrigin

  @Serializable
  @SerialName("greeting")
  data object Greeting : StoredOrigin
}

@Serializable
private sealed interface StoredEjsError {
  @Serializable
  @SerialName("threw")
  class Threw(val message: String, val line: Int?) : StoredEjsError

  @Serializable
  @SerialName("fieldOutOfTime")
  data object FieldOutOfTime : StoredEjsError

  @Serializable
  @SerialName("generationOutOfTime")
  data object GenerationOutOfTime : StoredEjsError

  @Serializable
  @SerialName("outOfMemory")
  data object OutOfMemory : StoredEjsError
}

@Serializable
private class StoredSection(
  val origin: StoredOrigin,
  val role: String,
  val text: String,
  val tokens: Int,
  val kind: CountKind,
  val ejsErrors: List<StoredEjsError> = emptyList(),
)

@Serializable
private data class StoredDetails(
  val host: String,
  val budget: Int,
  val characterName: String,
  val used: UsedLibrary,
  val sections: List<StoredSection>,
  val dropped: List<StoredSection>,
  val firedEntries: List<FiredLorebookEntry>,
  val seed: Long? = null,
  val failedLoreKeys: List<FailedLorebookKey> = emptyList(),
  val failedRegexScripts: List<FailedRegexScript> = emptyList(),
  val rewrittenByRegexScripts: List<RewrittenByRegex> = emptyList(),
)

internal fun ContextLog.toEntity(): ContextLogEntity = ContextLogEntity(
  summary = ContextLogSummaryColumns(
    id = summary.id,
    chatId = summary.chatId,
    sentAt = summary.sentAt.toEpochMilliseconds(),
    kind = summary.kind,
    failure = summary.failure,
    model = summary.model,
    totalTokens = summary.total.tokens,
    totalKind = summary.total.kind,
    latestMessage = summary.latestMessage,
    latestMessageBy = summary.latestMessageBy,
    writesAs = summary.writesAs,
  ),
  details = StoredJson.encodeToString(
    StoredDetails(
      host = host,
      budget = budget,
      characterName = characterName,
      used = used,
      sections = sections.map { it.stored() },
      dropped = dropped.map { it.stored() },
      firedEntries = firedEntries,
      seed = seed,
      failedLoreKeys = failedLoreKeys,
      failedRegexScripts = failedRegexScripts,
      rewrittenByRegexScripts = rewrittenByRegexScripts,
    ),
  ),
)

internal fun ContextLogEntity.toLog(): ContextLog {
  val details = StoredJson.decodeFromString<StoredDetails>(details)
  return ContextLog(
    summary = summary.toSummary(),
    host = details.host,
    budget = details.budget,
    characterName = details.characterName,
    used = details.used,
    sections = details.sections.map { it.logged() },
    dropped = details.dropped.map { it.logged() },
    firedEntries = details.firedEntries,
    seed = details.seed,
    failedLoreKeys = details.failedLoreKeys,
    failedRegexScripts = details.failedRegexScripts,
    rewrittenByRegexScripts = details.rewrittenByRegexScripts,
  )
}

internal fun ContextLogSummaryColumns.toSummary(): ContextLogSummary = ContextLogSummary(
  id = id,
  chatId = chatId,
  sentAt = Instant.fromEpochMilliseconds(sentAt),
  kind = kind,
  failure = failure,
  model = model,
  total = TokenCount(totalTokens, totalKind),
  latestMessage = latestMessage,
  latestMessageBy = latestMessageBy,
  writesAs = writesAs,
)

private fun LoggedSection.stored() =
  StoredSection(origin.stored(), role.name, text, count.tokens, count.kind, ejsErrors.map { it.stored() })

private fun StoredSection.logged() = LoggedSection(
  origin.logged(),
  PromptRole.valueOf(role),
  text,
  TokenCount(tokens, kind),
  ejsErrors.map { it.logged() },
)

private fun EjsError.stored(): StoredEjsError = when (this) {
  is EjsError.Threw -> StoredEjsError.Threw(message, line)
  EjsError.FieldOutOfTime -> StoredEjsError.FieldOutOfTime
  EjsError.GenerationOutOfTime -> StoredEjsError.GenerationOutOfTime
  EjsError.OutOfMemory -> StoredEjsError.OutOfMemory
}

private fun StoredEjsError.logged(): EjsError = when (this) {
  is StoredEjsError.Threw -> EjsError.Threw(message, line)
  StoredEjsError.FieldOutOfTime -> EjsError.FieldOutOfTime
  StoredEjsError.GenerationOutOfTime -> EjsError.GenerationOutOfTime
  StoredEjsError.OutOfMemory -> EjsError.OutOfMemory
}

private fun LogOrigin.stored(): StoredOrigin = when (this) {
  is LogOrigin.Placed -> storedPlaced()
  LogOrigin.Message -> StoredOrigin.Message
  LogOrigin.Greeting -> StoredOrigin.Greeting
}

private fun LogOrigin.Placed.storedPlaced(): StoredOrigin = when (this) {
  is LogOrigin.PresetEntry -> StoredOrigin.PresetEntry(name)
  LogOrigin.NewChat -> StoredOrigin.NewChat
  LogOrigin.OpeningTurn -> StoredOrigin.OpeningTurn
  is LogOrigin.Character -> StoredOrigin.Character(part)
  is LogOrigin.Persona -> StoredOrigin.Persona(name)
  is LogOrigin.Wrapper -> StoredOrigin.Wrapper(prompt)
  is LogOrigin.Lorebook -> StoredOrigin.Lorebook(name)
  is LogOrigin.MarkedLore -> StoredOrigin.MarkedLore(marker, entry)
  LogOrigin.SummaryPrompt -> StoredOrigin.SummaryPrompt
  LogOrigin.SummarySources -> StoredOrigin.SummarySources
  LogOrigin.WritingPrompt -> StoredOrigin.WritingPrompt
  LogOrigin.WritingDraft -> StoredOrigin.WritingDraft
}

private fun StoredOrigin.logged(): LogOrigin = when (this) {
  is StoredOrigin.Placed -> loggedPlaced()
  StoredOrigin.Message -> LogOrigin.Message
  StoredOrigin.Greeting -> LogOrigin.Greeting
}

private fun StoredOrigin.Placed.loggedPlaced(): LogOrigin = when (this) {
  is StoredOrigin.PresetEntry -> LogOrigin.PresetEntry(name)
  StoredOrigin.NewChat -> LogOrigin.NewChat
  StoredOrigin.OpeningTurn -> LogOrigin.OpeningTurn
  is StoredOrigin.Character -> LogOrigin.Character(part)
  is StoredOrigin.Persona -> LogOrigin.Persona(name)
  is StoredOrigin.Wrapper -> LogOrigin.Wrapper(prompt)
  is StoredOrigin.Lorebook -> LogOrigin.Lorebook(name)
  is StoredOrigin.MarkedLore -> LogOrigin.MarkedLore(marker, entry)
  StoredOrigin.SummaryPrompt -> LogOrigin.SummaryPrompt
  StoredOrigin.SummarySources -> LogOrigin.SummarySources
  StoredOrigin.WritingPrompt -> LogOrigin.WritingPrompt
  StoredOrigin.WritingDraft -> LogOrigin.WritingDraft
}
