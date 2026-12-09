package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.prompt.macros.expandMacros
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.template.engine.RegexMatch
import dev.marzahn.gloriana.logic.template.engine.RegexMatchesOutcome
import dev.marzahn.gloriana.logic.template.engine.ScriptLimits
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

fun interface RegexMatcher {
  suspend fun match(
    pattern: String,
    flags: String,
    text: String,
    limit: Duration,
  ): ScriptResult<RegexMatchesOutcome>
}

internal val RegexScript.runsInChat: Boolean
  get() = !disabled && !summarisationOnly

internal val RegexScript.runsOnSummarisation: Boolean
  get() = !disabled && summarisationOnly

internal val RegexScript.isRunnable: Boolean
  get() = (runsInChat || runsOnSummarisation) && findRegex.isNotEmpty()

object RegexScriptRunner {
  val perScriptTimeout: Duration = 20.milliseconds
  val sessionLimits: ScriptLimits = ScriptLimits(
    perCall = perScriptTimeout,
    perTask = 500.milliseconds,
    memoryBytes = 32L * 1024 * 1024,
  )

  fun appliesTo(
    script: RegexScript,
    placement: RegexPlacement,
    mode: RegexRunMode,
    depth: Int? = null,
  ): Boolean =
    script.findRegex.isNotEmpty() &&
      matchesMode(script, mode, placement) &&
      (depth == null || matchesDepth(script, depth))

  suspend fun runAll(
    scripts: List<RegexScript>,
    rawText: String,
    placement: RegexPlacement,
    mode: RegexRunMode,
    macros: MacroContext,
    matcher: RegexMatcher,
    depth: Int? = null,
  ): RegexRunResult {
    if (rawText.isEmpty() || scripts.isEmpty()) return RegexRunResult(rawText)
    var current = rawText
    val errors = mutableListOf<RegexScriptError>()
    for (script in scripts) {
      if (!appliesTo(script, placement, mode, depth)) continue
      val step = runOne(script, current, macros, matcher)
      current = step.text
      errors += step.errors
    }
    return RegexRunResult(current, errors)
  }

  suspend fun runOne(
    script: RegexScript,
    rawText: String,
    macros: MacroContext,
    matcher: RegexMatcher,
  ): RegexRunResult = when {
    !script.isRunnable || rawText.isEmpty() -> RegexRunResult(rawText)
    else -> {
      val parsed = FindRegexParser.parse(substitutedFindRegex(script, macros))
      if (parsed == null) {
        failed(script, rawText, RegexFailureReason.InvalidPattern("Invalid regular expression"))
      } else {
        when (val result = matcher.match(parsed.pattern, parsed.flags, rawText, perScriptTimeout)) {
          is ScriptResult.Value -> handleOutcome(script, rawText, macros, result.value)
          ScriptResult.OutOfTime -> failed(script, rawText, RegexFailureReason.OutOfTime)
          ScriptResult.OutOfMemory -> failed(script, rawText, RegexFailureReason.OutOfMemory)
          is ScriptResult.Failed -> failed(script, rawText, RegexFailureReason.Failed(result.message))
        }
      }
    }
  }

  private fun matchesMode(script: RegexScript, mode: RegexRunMode, placement: RegexPlacement): Boolean = when (mode) {
    RegexRunMode.Display ->
      script.runsInChat && placement.code in script.placement &&
        (script.markdownOnly || !script.promptOnly)
    RegexRunMode.Prompt ->
      script.runsInChat && placement.code in script.placement &&
        (script.promptOnly || !script.markdownOnly)
    RegexRunMode.Summarisation -> script.runsOnSummarisation
  }

  private fun matchesDepth(script: RegexScript, depth: Int): Boolean {
    val min = script.minDepth
    val max = script.maxDepth
    val aboveMin = min == null || min < -1 || depth >= min
    val belowMax = max == null || max < 0 || depth <= max
    return aboveMin && belowMax
  }

  private fun substitutedFindRegex(script: RegexScript, macros: MacroContext): String =
    when (RegexSubstituteMode.fromCode(script.substituteRegex)) {
      RegexSubstituteMode.None -> script.findRegex
      RegexSubstituteMode.Raw -> script.findRegex.expandMacros(macros)
      RegexSubstituteMode.Escaped -> script.findRegex.expandMacros(macros, FindRegexParser::sanitizeMacro)
    }

  private fun handleOutcome(
    script: RegexScript,
    rawText: String,
    macros: MacroContext,
    outcome: RegexMatchesOutcome,
  ): RegexRunResult = when (outcome) {
    is RegexMatchesOutcome.InvalidPattern ->
      failed(script, rawText, RegexFailureReason.InvalidPattern(outcome.message))
    is RegexMatchesOutcome.Matches ->
      if (outcome.matches.isEmpty()) {
        RegexRunResult(rawText)
      } else {
        RegexRunResult(applyMatches(script, rawText, outcome.matches, macros))
      }
  }

  private fun applyMatches(
    script: RegexScript,
    rawText: String,
    matches: List<RegexMatch>,
    macros: MacroContext,
  ): String {
    val template = script.replaceString.replace(MATCH_MACRO) { "$0" }
    val expandedTrims = script.trimStrings.map { it.expandMacros(macros) }.filter(String::isNotEmpty)
    return buildString(rawText.length) {
      var cursor = 0
      for (match in matches) {
        if (match.index < cursor) continue
        append(rawText, cursor, match.index)
        val withGroups = GROUP_REFERENCE.replace(template) { ref ->
          val captured = capturedValue(match, ref)
          if (captured.isNullOrEmpty()) "" else trimValue(captured, expandedTrims)
        }
        append(withGroups.expandMacros(macros))
        cursor = match.index + (match.groups.firstOrNull()?.length ?: 0)
      }
      if (cursor <= rawText.length) append(rawText, cursor, rawText.length)
    }
  }

  private fun capturedValue(match: RegexMatch, reference: MatchResult): String? {
    val number = reference.groupValues[1]
    return if (number.isNotEmpty()) {
      number.toIntOrNull()?.let { match.groups.getOrNull(it) }
    } else {
      match.namedGroups[reference.groupValues[2]]
    }
  }

  private fun trimValue(value: String, trims: List<String>): String {
    var result = value
    for (trim in trims) result = result.replace(trim, "")
    return result
  }

  private fun failed(script: RegexScript, rawText: String, reason: RegexFailureReason): RegexRunResult =
    RegexRunResult(rawText, listOf(RegexScriptError(script.id, script.scriptName, reason)))

  private val MATCH_MACRO = Regex("""\{\{match\}\}""", RegexOption.IGNORE_CASE)
  private val GROUP_REFERENCE = Regex("""\$(\d+)|\$<([^>]+)>""")
}
