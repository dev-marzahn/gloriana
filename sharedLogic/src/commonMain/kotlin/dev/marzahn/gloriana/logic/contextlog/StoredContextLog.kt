package dev.marzahn.gloriana.logic.contextlog

import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.prompt.SectionOrigin
import dev.marzahn.gloriana.logic.storage.StoredJson
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
private sealed interface StoredOrigin {
  @Serializable
  @SerialName("entry")
  class Entry(val identifier: String) : StoredOrigin

  @Serializable
  @SerialName("message")
  class Message(val id: Uuid) : StoredOrigin

  @Serializable
  @SerialName("newChat")
  data object NewChat : StoredOrigin

  @Serializable
  @SerialName("exampleMessages")
  data object ExampleMessages : StoredOrigin

  @Serializable
  @SerialName("characterNote")
  data object CharacterNote : StoredOrigin

  @Serializable
  @SerialName("openingTurn")
  data object OpeningTurn : StoredOrigin
}

@Serializable
private class StoredSection(
  val origin: StoredOrigin,
  val role: SectionRole,
  val text: String,
  val tokens: Int,
  val kind: CountKind,
)

@Serializable
private class StoredDetails(
  val host: String,
  val budget: Int,
  val used: UsedLibrary,
  val entryNames: Map<String, String>,
  val sections: List<StoredSection>,
  val dropped: List<StoredSection>,
  val firedEntries: List<FiredLorebookEntry>,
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
  ),
  details = StoredJson.encodeToString(
    StoredDetails(
      host = host,
      budget = budget,
      used = used,
      entryNames = entryNames,
      sections = sections.map { it.stored() },
      dropped = dropped.map { it.stored() },
      firedEntries = firedEntries,
    ),
  ),
)

internal fun ContextLogEntity.toLog(): ContextLog {
  val details = StoredJson.decodeFromString<StoredDetails>(details)
  return ContextLog(
    summary = summary.toSummary(),
    host = details.host,
    budget = details.budget,
    used = details.used,
    entryNames = details.entryNames,
    sections = details.sections.map { it.logged() },
    dropped = details.dropped.map { it.logged() },
    firedEntries = details.firedEntries,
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
)

private fun LoggedSection.stored() = StoredSection(origin.stored(), role, text, count.tokens, count.kind)

private fun StoredSection.logged() = LoggedSection(origin.logged(), role, text, TokenCount(tokens, kind))

private fun SectionOrigin.stored(): StoredOrigin = when (this) {
  is SectionOrigin.Entry -> StoredOrigin.Entry(identifier)
  is SectionOrigin.Message -> StoredOrigin.Message(id)
  SectionOrigin.NewChat -> StoredOrigin.NewChat
  SectionOrigin.ExampleMessages -> StoredOrigin.ExampleMessages
  SectionOrigin.CharacterNote -> StoredOrigin.CharacterNote
  SectionOrigin.OpeningTurn -> StoredOrigin.OpeningTurn
}

private fun StoredOrigin.logged(): SectionOrigin = when (this) {
  is StoredOrigin.Entry -> SectionOrigin.Entry(identifier)
  is StoredOrigin.Message -> SectionOrigin.Message(id)
  StoredOrigin.NewChat -> SectionOrigin.NewChat
  StoredOrigin.ExampleMessages -> SectionOrigin.ExampleMessages
  StoredOrigin.CharacterNote -> SectionOrigin.CharacterNote
  StoredOrigin.OpeningTurn -> SectionOrigin.OpeningTurn
}
