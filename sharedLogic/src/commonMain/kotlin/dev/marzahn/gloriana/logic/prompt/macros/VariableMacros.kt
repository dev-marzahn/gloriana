package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.prompt.macros.Expansion.Expanded
import dev.marzahn.gloriana.logic.variables.ScopedVariables
import dev.marzahn.gloriana.logic.variables.VariableScope

private val NameOnly = 1..1
private val NameAndValue = 2..2

enum class VariableOperation(
  internal val prefix: String,
  internal val arity: IntRange,
  internal val apply: ScopedVariables.(arguments: List<String>) -> String?,
  private val exampleValue: String? = null,
) {
  Set("set", NameAndValue, { (name, value) -> "".takeIf { set(name, value) } }, "value"),
  Get("get", NameOnly, { (name) -> read(name) }),
  Add("add", NameAndValue, { (name, value) -> add(name, value)?.let { "" } }, "1"),
  Increment("inc", NameOnly, { (name) -> increment(name) }),
  Decrement("dec", NameOnly, { (name) -> decrement(name) }),
  ;

  internal fun example(name: String): MacroExample =
    MacroExample.called(name, ARGUMENT_SEPARATOR, EXAMPLE_NAME, listOfNotNull(exampleValue))
}

private const val EXAMPLE_NAME = "name"

private val VariableScope.infix: String
  get() = when (this) {
    VariableScope.Chat -> ""
    VariableScope.Global -> "global"
  }

internal fun variableMacros(): List<Macro> = VariableScope.entries.flatMap { scope ->
  VariableOperation.entries.map { operation -> variableMacro(operation, scope) }
}

private fun variableMacro(operation: VariableOperation, scope: VariableScope): Macro {
  return Macro(
    example = operation.example("${operation.prefix}${scope.infix}var"),
    meaning = MacroMeaning.Variable(operation, scope),
    arity = operation.arity,
    body = MacroBody.Inline {
      operation.apply(context.variables[scope], arguments)?.let(::Expanded) ?: Expansion.AsWritten
    },
  )
}
