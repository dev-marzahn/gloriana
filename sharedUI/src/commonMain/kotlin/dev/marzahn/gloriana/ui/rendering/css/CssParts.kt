package dev.marzahn.gloriana.ui.rendering.css

internal fun splitOutsideBrackets(value: String, isSeparator: (Char) -> Boolean): List<String> {
  val parts = mutableListOf(StringBuilder())
  var depth = 0
  value.forEach { char ->
    if (char == '(') depth++
    if (char == ')') depth--
    if (depth == 0 && isSeparator(char)) parts += StringBuilder() else parts.last().append(char)
  }
  return parts.map { it.trim().toString() }
}
