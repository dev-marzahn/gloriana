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
  ): RegexRunResult = runAllFrom(scripts, rawText, 0, placement, mode, macros, matcher, depth)

  suspend fun runAllFrom(
    scripts: List<RegexScript>,
    rawText: String,
    rewriteFrom: Int,
    placement: RegexPlacement,
    mode: RegexRunMode,
    macros: MacroContext,
    matcher: RegexMatcher,
    depth: Int? = null,
  ): RegexRunResult {
    if (rawText.isEmpty() || scripts.isEmpty()) return RegexRunResult(rawText)
    var current = rawText
    var boundary = rewriteFrom.coerceIn(0, rawText.length)
    val errors = mutableListOf<RegexScriptError>()
    val rewrittenBy = mutableListOf<String>()
    for (script in scripts) {
      if (!appliesTo(script, placement, mode, depth)) continue
      val step = runStep(script, current, boundary, macros, matcher)
      if (step.result.text != current) rewrittenBy += script.scriptName.ifBlank { UNNAMED_REGEX_SCRIPT }
      current = step.result.text
      boundary = step.nextBoundary
      errors += step.result.errors
    }
    return RegexRunResult(current, errors, rewrittenBy)
  }

  suspend fun runOne(
    script: RegexScript,
    rawText: String,
    macros: MacroContext,
    matcher: RegexMatcher,
  ): RegexRunResult = runStep(script, rawText, 0, macros, matcher).result

  private suspend fun runStep(
    script: RegexScript,
    rawText: String,
    rewriteFrom: Int,
    macros: MacroContext,
    matcher: RegexMatcher,
  ): BoundedRun {
    val unchanged = BoundedRun(RegexRunResult(rawText), rewriteFrom)
    fun failed(reason: RegexFailureReason) =
      BoundedRun(RegexRunResult(rawText, listOf(RegexScriptError(script.id, script.scriptName, reason))), rewriteFrom)
    if (!script.isRunnable || rawText.isEmpty()) return unchanged
    val parsed = FindRegexParser.parse(substitutedFindRegex(script, macros))
    return if (parsed == null) {
      failed(RegexFailureReason.InvalidPattern("Invalid regular expression"))
    } else {
      when (val result = matcher.match(parsed.pattern, parsed.flags, rawText, perScriptTimeout)) {
        is ScriptResult.Value -> when (val value = result.value) {
          is RegexMatchesOutcome.InvalidPattern -> failed(RegexFailureReason.InvalidPattern(value.message))
          is RegexMatchesOutcome.Matches ->
            if (value.matches.isEmpty()) {
              unchanged
            } else {
              applyMatches(script, rawText, value.matches, macros, rewriteFrom)
            }
        }
        ScriptResult.OutOfTime -> failed(RegexFailureReason.OutOfTime)
        ScriptResult.OutOfMemory -> failed(RegexFailureReason.OutOfMemory)
        is ScriptResult.Failed -> failed(RegexFailureReason.Failed(result.message))
      }
    }
  }

  private fun matchesMode(script: RegexScript, mode: RegexRunMode, placement: RegexPlacement): Boolean =
    if (mode == RegexRunMode.Summarisation) {
      script.runsOnSummarisation
    } else {
      script.runsInChat && placement.code in script.placement && mode in script.timing.modes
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

  private fun applyMatches(
    script: RegexScript,
    rawText: String,
    matches: List<RegexMatch>,
    macros: MacroContext,
    rewriteFrom: Int,
  ): BoundedRun {
    val template = script.replaceString.replace(MATCH_MACRO) { "$0" }
    val expandedTrims = script.trimStrings.map { it.expandMacros(macros) }.filter(String::isNotEmpty)
    var nextBoundary = rewriteFrom
    val rewritten = buildString(rawText.length) {
      var cursor = 0
      for (match in matches) {
        val matchLength = match.groups.firstOrNull()?.length ?: 0
        val matchEnd = match.index + matchLength
        val touchesNew = matchEnd > rewriteFrom || (matchLength == 0 && match.index >= rewriteFrom)
        if (match.index < cursor || !touchesNew) continue
        if (match.index < nextBoundary) nextBoundary = match.index
        append(rawText, cursor, match.index)
        val withGroups = GROUP_REFERENCE.replace(template) { ref ->
          val captured = capturedValue(match, ref)
          if (captured.isNullOrEmpty()) "" else trimValue(captured, expandedTrims)
        }
        append(withGroups.expandMacros(macros))
        cursor = matchEnd
      }
      if (cursor <= rawText.length) append(rawText, cursor, rawText.length)
    }
    return BoundedRun(RegexRunResult(rewritten), nextBoundary.coerceIn(0, rewritten.length))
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

  private data class BoundedRun(val result: RegexRunResult, val nextBoundary: Int)

  private val MATCH_MACRO = Regex("""\{\{match\}\}""", RegexOption.IGNORE_CASE)
  private val GROUP_REFERENCE = Regex("""\$(\d+)|\$<([^>]+)>""")
}
