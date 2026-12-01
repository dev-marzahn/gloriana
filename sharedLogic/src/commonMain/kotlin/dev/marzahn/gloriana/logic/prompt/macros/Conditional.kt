package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.prompt.macros.Expansion.Expanded
import dev.marzahn.gloriana.logic.variables.VariableScope
import dev.marzahn.gloriana.logic.variables.isJavaScriptWhitespace
import dev.marzahn.gloriana.logic.variables.trimmedAsJavaScript

private const val CHAT_VARIABLE_MARK = "."
private val negation = Regex("""^\s*!\s*""")
private val variableShorthand = Regex("""([.$])([a-zA-Z](?:[\w\-]*\w)?)""")
private val falseWords = setOf("off", "false", "0")
private val lineIndent = Regex("""^[ \t]*""")

internal fun BlockCall.conditional(): Expansion {
  val (condition, content) = arguments
  val negated = negation.containsMatchIn(condition)
  val holds = resolvedCondition(condition.replaceFirst(negation, "")).isTruthy() != negated
  val branches = content.conditionBranches()
  val branch = (if (holds) branches.shown else branches.otherwise) ?: return Expanded("")
  val shown = resolve(branch)
  return Expanded(if (keepsWhitespace) shown else shown.trimmedAndDedented())
}

private fun BlockCall.resolvedCondition(condition: String): String {
  val resolved = resolve(condition)
  val shorthand = variableShorthand.matchEntire(resolved)
  return when {
    shorthand != null -> {
      val (mark, name) = shorthand.destructured
      val scope = if (mark == CHAT_VARIABLE_MARK) VariableScope.Chat else VariableScope.Global
      context.variables[scope].read(name)
    }
    macros[resolved]?.arity?.first == 0 -> resolve("{{$resolved}}")
    else -> resolved
  }
}

private fun String.isTruthy(): Boolean = isNotEmpty() && trimmedAsJavaScript().lowercase() !in falseWords

private fun String.trimmedAndDedented(): String {
  val lines = split('\n')
  val baseIndent = lines.firstOrNull { it.trimmedAsJavaScript().isNotEmpty() }?.indent() ?: 0
  if (baseIndent == 0) return trimmedAsJavaScript()
  return lines.joinToString("\n") { line ->
    if (line.indent() >= baseIndent) line.drop(baseIndent) else line.trimStart(Char::isJavaScriptWhitespace)
  }.trimmedAsJavaScript()
}

private fun String.indent(): Int = lineIndent.find(this)?.value?.length ?: 0
