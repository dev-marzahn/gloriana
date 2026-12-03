package dev.marzahn.gloriana.ui.contextlog

import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.contextlog.CharacterPart
import dev.marzahn.gloriana.logic.contextlog.ContextLog
import dev.marzahn.gloriana.logic.contextlog.ContextLogSummary
import dev.marzahn.gloriana.logic.contextlog.FiredLorebookEntry
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.contextlog.LoggedSection
import dev.marzahn.gloriana.logic.contextlog.RequestFailure
import dev.marzahn.gloriana.logic.contextlog.RequestKind
import dev.marzahn.gloriana.logic.contextlog.UsedLibrary
import dev.marzahn.gloriana.logic.template.ejs.EjsError
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import kotlin.time.Clock
import kotlin.uuid.Uuid

internal fun exact(tokens: Int) = TokenCount(tokens, CountKind.Exact)

internal fun estimated(tokens: Int) = TokenCount(tokens, CountKind.Estimate)

internal fun placed(
  origin: LogOrigin.Placed,
  text: String,
  tokens: Int = 10,
  role: SectionRole = SectionRole.System,
  ejsErrors: List<EjsError> = emptyList(),
) = LoggedSection(origin, role, text, exact(tokens), ejsErrors)

internal fun fromYou(text: String, tokens: Int = 10) =
  LoggedSection(LogOrigin.Message, SectionRole.User, text, exact(tokens), ejsErrors = emptyList())

internal fun fromAda(text: String, tokens: Int = 10) =
  LoggedSection(LogOrigin.Message, SectionRole.Assistant, text, exact(tokens), ejsErrors = emptyList())

internal fun greeting(text: String, tokens: Int = 10) =
  LoggedSection(LogOrigin.Greeting, SectionRole.Assistant, text, exact(tokens), ejsErrors = emptyList())

internal fun summary(
  total: TokenCount = exact(1_240),
  failure: RequestFailure? = null,
  latest: String = "Where did you leave the map?",
  latestBy: MessageRole = MessageRole.User,
  kind: RequestKind = RequestKind.Reply,
  writesAs: String = "Ada",
) = ContextLogSummary(
  id = Uuid.random(),
  chatId = Uuid.random(),
  sentAt = Clock.System.now(),
  kind = kind,
  failure = failure,
  model = "stub-model",
  total = total,
  latestMessage = latest,
  latestMessageBy = latestBy,
  writesAs = writesAs,
)

internal fun contextLog(
  summary: ContextLogSummary = summary(),
  sections: List<LoggedSection> = listOf(
    placed(LogOrigin.PresetEntry("Main Prompt"), "Write the next reply."),
    placed(LogOrigin.Character(CharacterPart.Description), "Ada keeps the lighthouse."),
    greeting("The lamp is lit."),
    fromYou("Where did you leave the map?"),
  ),
  dropped: List<LoggedSection> = emptyList(),
  fired: List<FiredLorebookEntry> = emptyList(),
) = ContextLog(
  summary = summary,
  host = "Stub host",
  budget = 8_000,
  characterName = "Ada",
  used = UsedLibrary("Default", listOf("Coast"), emptyList()),
  sections = sections,
  dropped = dropped,
  firedEntries = fired,
)
