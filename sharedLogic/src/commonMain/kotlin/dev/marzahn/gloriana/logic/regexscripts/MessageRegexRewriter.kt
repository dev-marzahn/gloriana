package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.chat.EditTransformResult
import dev.marzahn.gloriana.logic.chat.MessageEditTransform
import dev.marzahn.gloriana.logic.chat.MessageReceiveTransform
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.ReceiveTransformResult
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.contextlog.FailedRegexScript
import dev.marzahn.gloriana.logic.contextlog.RewriteTarget
import dev.marzahn.gloriana.logic.contextlog.RewrittenByRegex
import dev.marzahn.gloriana.logic.prompt.macros.MacroContext
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import kotlin.uuid.Uuid

internal data class UserRewriteResult(
  val text: String,
  val rewrittenBy: List<RewrittenByRegex> = emptyList(),
  val errors: List<FailedRegexScript> = emptyList(),
)

private data class RewriteInput(
  val text: String,
  val placement: RegexPlacement,
  val rewriteFrom: Int,
  val hasNewText: Boolean,
)

internal class MessageRegexRewriter(
  private val engine: ScriptEngine,
  private val scripts: ChatRegexScripts,
  private val macroContexts: ChatMacroContexts,
  private val log: ProblemLog,
) : MessageEditTransform, MessageReceiveTransform {
  suspend fun rewriteUserOnReceive(
    scripts: List<RegexScript>,
    text: String,
    macros: MacroContext,
  ): UserRewriteResult {
    val input = RewriteInput(text, RegexPlacement.UserInput, rewriteFrom = 0, hasNewText = text.isNotEmpty())
    return failingAs({ cause ->
      val failed = logFailure("User message regex rewrite failed", cause)
      UserRewriteResult(text, errors = listOf(failed))
    }) {
      val run = runTargets(scripts, listOf(input), RegexRunMode.Receive, depth = 0) { macros }.single()
      UserRewriteResult(
        text = run.text,
        rewrittenBy = run.rewrittenBy.map { RewrittenByRegex(RewriteTarget.UserMessage, it) },
        errors = run.errors.map { it.toFailed() },
      )
    }
  }

  override suspend fun transformReply(
    chatId: Uuid,
    prefix: ReplyText,
    added: ReplyText,
  ): ReceiveTransformResult = failingAs({ cause ->
    val failed = logFailure("Reply regex rewrite failed", cause)
    ReceiveTransformResult(prefix + added, errors = listOf(failed))
  }) {
    val chatScripts = scripts.forChat(chatId)
    val targeted = listOf(
      RewriteTarget.Reply to RewriteInput(
        text = prefix.text + added.text,
        placement = RegexPlacement.AiOutput,
        rewriteFrom = prefix.text.length,
        hasNewText = added.text.isNotEmpty(),
      ),
      RewriteTarget.Reasoning to RewriteInput(
        text = prefix.reasoning + added.reasoning,
        placement = RegexPlacement.Reasoning,
        rewriteFrom = prefix.reasoning.length,
        hasNewText = added.reasoning.isNotEmpty(),
      ),
    )
    val runs = runTargets(chatScripts, targeted.map { it.second }, RegexRunMode.Receive, depth = 0) {
      macroContexts.snapshot(chatId).context
    }
    val byTarget = targeted.map { it.first }.zip(runs)
    ReceiveTransformResult(
      reply = ReplyText(runs.first().text, runs.last().text),
      rewrittenBy = byTarget.flatMap { (target, run) -> run.rewrittenBy.map { RewrittenByRegex(target, it) } },
      errors = runs.flatMap { run -> run.errors.map { it.toFailed() } },
    )
  }

  override suspend fun transform(
    chatId: Uuid,
    role: MessageRole,
    depth: Int?,
    text: String,
  ): EditTransformResult = failingAs({ cause ->
    val failed = logFailure("Edited message regex rewrite failed", cause)
    EditTransformResult(text, errors = listOf(failed))
  }) {
    val chatScripts = if (text.isEmpty()) emptyList() else scripts.forChat(chatId)
    val input = RewriteInput(text, role.regexPlacement(), rewriteFrom = 0, hasNewText = text.isNotEmpty())
    val run = runTargets(chatScripts, listOf(input), RegexRunMode.Edit, depth) {
      macroContexts.snapshot(chatId).context
    }.single()
    EditTransformResult(run.text, run.errors.map { it.toFailed() })
  }

  private suspend fun runTargets(
    scripts: List<RegexScript>,
    inputs: List<RewriteInput>,
    mode: RegexRunMode,
    depth: Int?,
    macrosProvider: suspend () -> MacroContext,
  ): List<RegexRunResult> {
    val applicablePerInput = inputs.map { input ->
      if (!input.hasNewText) {
        emptyList()
      } else {
        scripts.filter { RegexScriptRunner.appliesTo(it, input.placement, mode, depth) }
      }
    }
    if (applicablePerInput.all(List<RegexScript>::isEmpty)) {
      return inputs.map { RegexRunResult(it.text) }
    }
    val macros = macrosProvider()
    return engine.open(RegexScriptRunner.sessionLimits).use { session ->
      inputs.zip(applicablePerInput).map { (input, applicable) ->
        if (applicable.isEmpty()) {
          RegexRunResult(input.text)
        } else {
          RegexScriptRunner.runAllFrom(
            scripts = applicable,
            rawText = input.text,
            rewriteFrom = input.rewriteFrom,
            placement = input.placement,
            mode = mode,
            macros = macros,
            matcher = session::regexMatches,
            depth = depth,
          )
        }
      }
    }
  }

  private fun logFailure(message: String, cause: Exception): FailedRegexScript {
    log.record(message, cause)
    return FailedRegexScript(UNNAMED_REGEX_SCRIPT, cause.message?.ifBlank { null } ?: message)
  }
}

private fun RegexScriptError.toFailed(): FailedRegexScript =
  FailedRegexScript(scriptName.ifBlank { UNNAMED_REGEX_SCRIPT }, describe())
