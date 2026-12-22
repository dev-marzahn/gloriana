package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.contextlog.FailedRegexScript
import dev.marzahn.gloriana.logic.summary.SummarySourceResult
import dev.marzahn.gloriana.logic.summary.SummarySourceTransform
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import kotlin.uuid.Uuid

private class SummarisationRegexFailure : Exception()

internal class SummarisationRegexTransform(
  private val scripts: ChatRegexScripts,
  private val engine: ScriptEngine,
  private val macroContexts: ChatMacroContexts,
  private val problems: ProblemLog,
) : SummarySourceTransform {
  override suspend fun transform(text: String, chatId: Uuid): SummarySourceResult {
    val summaryScripts = if (text.isEmpty()) emptyList() else scripts.forSummarisation(chatId).filter { it.isRunnable }
    return if (summaryScripts.isEmpty()) {
      SummarySourceResult(text)
    } else {
      val macros = macroContexts.snapshot(chatId).context
      val result = engine.open(RegexScriptRunner.sessionLimits).use { session ->
        RegexScriptRunner.runAll(
          scripts = summaryScripts,
          rawText = text,
          placement = RegexPlacement.AiOutput,
          mode = RegexRunMode.Summarisation,
          macros = macros,
          matcher = session::regexMatches,
        )
      }
      result.errors.forEach { error ->
        problems.record("A summarisation regex script failed: ${error.reason.fixedWords}", SummarisationRegexFailure())
      }
      SummarySourceResult(
        text = result.text,
        regexScripts = summaryScripts.map { it.scriptName },
        failedRegexScripts = result.errors.map { FailedRegexScript(it.scriptName, it.describe()) },
      )
    }
  }
}
