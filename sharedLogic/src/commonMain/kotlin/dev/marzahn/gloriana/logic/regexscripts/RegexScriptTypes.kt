package dev.marzahn.gloriana.logic.regexscripts

import kotlin.uuid.Uuid

private const val PLACEMENT_USER_INPUT = 1
private const val PLACEMENT_AI_OUTPUT = 2
private const val PLACEMENT_SLASH_COMMAND = 3
private const val PLACEMENT_WORLD_INFO = 5
private const val PLACEMENT_REASONING = 6

enum class RegexPlacement(val code: Int) {
  UserInput(PLACEMENT_USER_INPUT),
  AiOutput(PLACEMENT_AI_OUTPUT),
  SlashCommand(PLACEMENT_SLASH_COMMAND),
  WorldInfo(PLACEMENT_WORLD_INFO),
  Reasoning(PLACEMENT_REASONING),
}

enum class RegexSubstituteMode(val code: Int) {
  None(0),
  Raw(1),
  Escaped(2),
  ;

  companion object {
    fun fromCode(code: Int): RegexSubstituteMode = entries.firstOrNull { it.code == code } ?: None
  }
}

enum class RegexTiming(
  val markdownOnly: Boolean,
  val promptOnly: Boolean,
  val runOnEdit: Boolean,
  val tavoValue: String,
  val modes: Set<RegexRunMode>,
) {
  Display(
    markdownOnly = true,
    promptOnly = false,
    runOnEdit = false,
    tavoValue = "display",
    modes = setOf(RegexRunMode.Display),
  ),
  Send(
    markdownOnly = false,
    promptOnly = true,
    runOnEdit = false,
    tavoValue = "send",
    modes = setOf(RegexRunMode.Prompt),
  ),
  SendAndDisplay(
    markdownOnly = true,
    promptOnly = true,
    runOnEdit = false,
    tavoValue = "sendAndDisplay",
    modes = setOf(RegexRunMode.Display, RegexRunMode.Prompt),
  ),
  Receive(
    markdownOnly = false,
    promptOnly = false,
    runOnEdit = false,
    tavoValue = "receive",
    modes = setOf(RegexRunMode.Receive),
  ),
  ReceiveAndEdit(
    markdownOnly = false,
    promptOnly = false,
    runOnEdit = true,
    tavoValue = "editAndReceive",
    modes = setOf(RegexRunMode.Receive, RegexRunMode.Edit),
  ),
  ;

  companion object {
    fun fromFlags(markdownOnly: Boolean, promptOnly: Boolean, runOnEdit: Boolean): RegexTiming = when {
      markdownOnly && promptOnly -> SendAndDisplay
      markdownOnly -> Display
      promptOnly -> Send
      runOnEdit -> ReceiveAndEdit
      else -> Receive
    }

    fun fromTavo(raw: String?): RegexTiming? = when (raw) {
      null, "", Receive.tavoValue -> Receive
      Display.tavoValue -> Display
      Send.tavoValue -> Send
      SendAndDisplay.tavoValue -> SendAndDisplay
      ReceiveAndEdit.tavoValue -> ReceiveAndEdit
      else -> null
    }
  }
}

enum class RegexRunMode {
  Display,
  Prompt,
  Receive,
  Edit,
  Summarisation,
}

sealed interface RegexFailureReason {
  val fixedWords: String

  data class InvalidPattern(val message: String = "") : RegexFailureReason {
    override val fixedWords = "Invalid regular expression"
  }

  data object OutOfTime : RegexFailureReason {
    override val fixedWords = "Timed out"
  }

  data object OutOfMemory : RegexFailureReason {
    override val fixedWords = "Ran out of memory"
  }

  data class Failed(val message: String) : RegexFailureReason {
    override val fixedWords = "Failed"
  }
}

internal const val UNNAMED_REGEX_SCRIPT = "Unnamed regex script"

data class RegexScriptError(
  val scriptId: Uuid,
  val scriptName: String,
  val reason: RegexFailureReason,
) {
  fun describe(): String {
    val label = scriptName.ifBlank { UNNAMED_REGEX_SCRIPT }
    val detail = when (reason) {
      is RegexFailureReason.InvalidPattern -> reason.message.ifBlank { reason.fixedWords }
      is RegexFailureReason.Failed -> reason.message.ifBlank { reason.fixedWords }
      RegexFailureReason.OutOfTime, RegexFailureReason.OutOfMemory -> reason.fixedWords
    }
    return "$label: $detail"
  }
}

data class RegexRunResult(
  val text: String,
  val errors: List<RegexScriptError> = emptyList(),
  val rewrittenBy: List<String> = emptyList(),
)
