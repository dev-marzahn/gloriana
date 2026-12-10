package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.activation.FiredEntry
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import kotlin.uuid.Uuid

internal fun MessageRole.regexPlacement(): RegexPlacement = when (this) {
  MessageRole.User -> RegexPlacement.UserInput
  MessageRole.Character -> RegexPlacement.AiOutput
}

internal fun visibleMessageDepths(messages: List<ChatMessage>): Map<Uuid, Int> {
  val visible = messages.filterNot { it.hidden }
  val last = visible.lastIndex
  return visible.mapIndexed { index, message -> message.id to (last - index) }.toMap()
}

internal data class PromptRegexResult(
  val messages: List<ChatMessage>,
  val fired: List<FiredEntry>,
  val errors: List<RegexScriptError>,
)

internal suspend fun runPromptRegex(
  scripts: List<RegexScript>,
  messages: List<ChatMessage>,
  fired: List<FiredEntry>,
  macros: MacroContext,
  matcher: RegexMatcher,
): PromptRegexResult {
  if (scripts.isEmpty()) return PromptRegexResult(messages, fired, emptyList())
  val errors = mutableListOf<RegexScriptError>()
  val depths = visibleMessageDepths(messages)
  val updatedMessages = messages.map { message ->
    val depth = depths[message.id]
    if (depth == null) {
      message
    } else {
      val run = RegexScriptRunner.runAll(
        scripts = scripts,
        rawText = message.shown.text,
        placement = message.role.regexPlacement(),
        mode = RegexRunMode.Prompt,
        macros = macros,
        matcher = matcher,
        depth = depth,
      )
      errors += run.errors
      if (run.text == message.shown.text) message else message.copy(shown = message.shown.copy(text = run.text))
    }
  }
  val updatedFired = fired.map { entry ->
    val entryDepth = if (entry.position == EntryPosition.AtDepth) entry.depth else null
    val run = RegexScriptRunner.runAll(
      scripts = scripts,
      rawText = entry.content,
      placement = RegexPlacement.WorldInfo,
      mode = RegexRunMode.Prompt,
      macros = macros,
      matcher = matcher,
      depth = entryDepth,
    )
    errors += run.errors
    if (run.text == entry.content) entry else entry.withContent(run.text)
  }
  return PromptRegexResult(updatedMessages, updatedFired, errors)
}
