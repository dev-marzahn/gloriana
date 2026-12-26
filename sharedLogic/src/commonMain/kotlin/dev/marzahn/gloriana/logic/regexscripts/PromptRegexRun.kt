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
  suspend fun rewritten(text: String, placement: RegexPlacement, depth: Int?): String {
    val pass = RegexPass(placement, RegexRunMode.Prompt, depth)
    val run = RegexScriptRunner.runAll(scripts, text, pass, macros, matcher)
    errors += run.errors
    return run.text
  }
  val depths = visibleMessageDepths(messages)
  val updatedMessages = messages.map { message ->
    val depth = depths[message.id]
    if (depth == null) {
      message
    } else {
      val text = rewritten(message.shown.text, message.role.regexPlacement(), depth)
      if (text == message.shown.text) message else message.copy(shown = message.shown.copy(text = text))
    }
  }
  val updatedFired = fired.map { entry ->
    val entryDepth = if (entry.position == EntryPosition.AtDepth) entry.depth else null
    val content = rewritten(entry.content, RegexPlacement.WorldInfo, entryDepth)
    if (content == entry.content) entry else entry.withContent(content)
  }
  return PromptRegexResult(updatedMessages, updatedFired, errors)
}
