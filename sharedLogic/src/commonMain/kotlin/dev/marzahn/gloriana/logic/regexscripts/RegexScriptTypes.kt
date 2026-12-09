package dev.marzahn.gloriana.logic.regexscripts

import kotlin.uuid.Uuid

private const val PLACEMENT_USER_INPUT = 1
private const val PLACEMENT_AI_OUTPUT = 2
private const val PLACEMENT_WORLD_INFO = 5
private const val PLACEMENT_REASONING = 6

enum class RegexPlacement(val code: Int) {
  UserInput(PLACEMENT_USER_INPUT),
  AiOutput(PLACEMENT_AI_OUTPUT),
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

enum class RegexRunMode {
  Display,
  Prompt,
  Summarisation,
}

sealed interface RegexFailureReason {
  data class InvalidPattern(val message: String) : RegexFailureReason

  data object OutOfTime : RegexFailureReason

  data object OutOfMemory : RegexFailureReason

  data class Failed(val message: String) : RegexFailureReason
}

data class RegexScriptError(
  val scriptId: Uuid,
  val scriptName: String,
  val reason: RegexFailureReason,
) {
  fun describe(): String {
    val label = scriptName.ifBlank { scriptId.toString() }
    val detail = when (reason) {
      is RegexFailureReason.InvalidPattern -> reason.message.ifBlank { "Invalid regular expression" }
      RegexFailureReason.OutOfTime -> "Timed out"
      RegexFailureReason.OutOfMemory -> "Ran out of memory"
      is RegexFailureReason.Failed -> reason.message.ifBlank { "Failed" }
    }
    return "$label: $detail"
  }
}

data class RegexRunResult(
  val text: String,
  val errors: List<RegexScriptError> = emptyList(),
)
