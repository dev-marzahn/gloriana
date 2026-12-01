package dev.marzahn.gloriana.logic.contextlog

import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.promptBudget
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.prompt.AssembledPrompt
import dev.marzahn.gloriana.logic.prompt.CountedSection
import dev.marzahn.gloriana.logic.prompt.SectionOrigin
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
  val preset: PresetContent,
  val prompt: AssembledPrompt,
)

internal fun SentRequest.logged(id: Uuid): ContextLog {
  val identifiers = prompt.sections.mapNotNullTo(HashSet()) { (it.origin as? SectionOrigin.Entry)?.identifier }
  return ContextLog(
    summary = ContextLogSummary(
      id = id,
      chatId = chatId,
      sentAt = sentAt,
      kind = kind,
      failure = null,
      model = connection.model,
      total = prompt.total,
      latestMessage = prompt.sections.lastOrNull { it.origin is SectionOrigin.Message }?.section?.text.orEmpty()
        .take(LATEST_MESSAGE_CHARACTERS),
    ),
    host = Url(connection.baseUrl).host,
    budget = connection.promptBudget,
    used = UsedLibrary(presetName, lorebooks = emptyList(), regexScripts = emptyList()),
    entryNames = preset.entries.filter { it.identifier in identifiers }.distinctBy { it.identifier }
      .associate { it.identifier to it.name },
    sections = prompt.sections.map { it.logged() },
    dropped = prompt.dropped.map { it.logged() },
    firedEntries = emptyList(),
  )
}

private fun CountedSection.logged() = LoggedSection(origin, section.role, section.text, count)
