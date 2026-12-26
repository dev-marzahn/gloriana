package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.template.engine.RegexMatchesOutcome
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import dev.marzahn.gloriana.logic.template.engine.ScriptSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

sealed interface FindRegexProblem {
  data class InvalidSyntax(val detail: String? = null) : FindRegexProblem

  data object TimedOut : FindRegexProblem

  data object OutOfMemory : FindRegexProblem

  data class Failed(val detail: String? = null) : FindRegexProblem
}

sealed interface FindRegexValidation {
  data object Valid : FindRegexValidation

  data class Invalid(val problem: FindRegexProblem) : FindRegexValidation
}

class FindRegexValidator(
  private val engine: ScriptEngine,
  private val patternChecks: CoroutineDispatcher = Dispatchers.Default,
) {
  suspend fun validate(findRegex: String): FindRegexValidation = withContext(patternChecks) {
    val parsed = FindRegexParser.parse(findRegex)
      ?: return@withContext FindRegexValidation.Invalid(FindRegexProblem.InvalidSyntax())
    engine.open(RegexScriptRunner.sessionLimits).use { session ->
      session.checkPattern(parsed)
    }
  }

  suspend fun invalidScriptIds(scripts: List<RegexScript>): Set<Uuid> = withContext(patternChecks) {
    val candidates = scripts.filter { it.findRegex.isNotBlank() }
    if (candidates.isEmpty()) return@withContext emptySet()
    val invalid = mutableSetOf<Uuid>()
    engine.open(RegexScriptRunner.sessionLimits).use { session ->
      for (script in candidates) {
        val parsed = FindRegexParser.parse(script.findRegex)
        if (parsed == null || session.checkPattern(parsed) is FindRegexValidation.Invalid) {
          invalid += script.id
        }
      }
    }
    invalid
  }

  private suspend fun ScriptSession.checkPattern(parsed: ParsedFindRegex): FindRegexValidation =
    when (val result = regexMatches(parsed.pattern, parsed.flags, "", RegexScriptRunner.perScriptTimeout)) {
      is ScriptResult.Value -> when (val value = result.value) {
        is RegexMatchesOutcome.Matches -> FindRegexValidation.Valid
        is RegexMatchesOutcome.InvalidPattern ->
          FindRegexValidation.Invalid(FindRegexProblem.InvalidSyntax(value.message.ifBlank { null }))
      }
      ScriptResult.OutOfTime -> FindRegexValidation.Invalid(FindRegexProblem.TimedOut)
      ScriptResult.OutOfMemory -> FindRegexValidation.Invalid(FindRegexProblem.OutOfMemory)
      is ScriptResult.Failed -> FindRegexValidation.Invalid(FindRegexProblem.Failed(result.message.ifBlank { null }))
    }
}
