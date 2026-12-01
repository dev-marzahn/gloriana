package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.prompt.macros.Expansion.Expanded
import dev.marzahn.gloriana.logic.variables.ScopedVariables
import dev.marzahn.gloriana.logic.variables.VariableScope

private val NameOnly = 1..1
private val NameAndValue = 2..2

enum class VariableOperation(
  internal val prefix: String,
  internal val exampleArguments: String,
  internal val arity: IntRange,
  internal val apply: ScopedVariables.(arguments: List<String>) -> String?,
) {
  Set("set", "::name::value", NameAndValue, { (name, value) -> "".takeIf { set(name, value) } }),
  Get("get", "::name", NameOnly, { (name) -> read(name) }),
  Add("add", "::name::1", NameAndValue, { (name, value) -> add(name, value)?.let { "" } }),
  Increment("inc", "::name", NameOnly, { (name) -> increment(name) }),
  Decrement("dec", "::name", NameOnly, { (name) -> decrement(name) }),
}

private val VariableScope.infix: String
  get() = when (this) {
    VariableScope.Chat -> ""
    VariableScope.Global -> "global"
  }

internal fun variableMacros(): List<Macro> = VariableScope.entries.flatMap { scope ->
  VariableOperation.entries.map { operation -> variableMacro(operation, scope) }
}

private fun variableMacro(operation: VariableOperation, scope: VariableScope): Macro {
  val name = "${operation.prefix}${scope.infix}var"
  return Macro(
    name = name,
    meaning = MacroMeaning.Variable(operation, scope),
    arity = operation.arity,
    written = "{{$name${operation.exampleArguments}}}",
    body = MacroBody.Inline {
      operation.apply(context.variables[scope], arguments)?.let(::Expanded) ?: Expansion.AsWritten
    },
  )
}
