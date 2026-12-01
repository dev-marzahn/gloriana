package dev.marzahn.gloriana.logic.lorebook.activation

private const val DECORATOR = "@@"
private const val ESCAPED_DECORATOR = "@@@"
internal const val ACTIVATE = "@@activate"
internal const val DONT_ACTIVATE = "@@dont_activate"
private val knownDecorators = listOf(ACTIVATE, DONT_ACTIVATE)

internal class Decorated(val decorators: List<String>, val content: String)

internal fun decorated(content: String): Decorated {
  if (!content.startsWith(DECORATOR)) return Decorated(emptyList(), content)
  val lines = content.split("\n")
  val head = lines.takeWhile { it.startsWith(DECORATOR) }
  val body = if (head.size < lines.size) lines.drop(head.size).joinToString("\n") else content
  return Decorated(decoratorsIn(head), body)
}

private class DecoratorParse(val decorators: List<String>, val afterUnknown: Boolean) {
  fun next(line: String): DecoratorParse = when {
    line.startsWith(ESCAPED_DECORATOR) && !afterUnknown -> this
    knownDecorators.any(line.unescaped()::startsWith) -> DecoratorParse(decorators + line.unescaped(), false)
    else -> DecoratorParse(decorators, true)
  }
}

private fun decoratorsIn(head: List<String>): List<String> =
  head.fold(DecoratorParse(emptyList(), afterUnknown = false), DecoratorParse::next).decorators

private fun String.unescaped(): String = if (startsWith(ESCAPED_DECORATOR)) drop(1) else this
