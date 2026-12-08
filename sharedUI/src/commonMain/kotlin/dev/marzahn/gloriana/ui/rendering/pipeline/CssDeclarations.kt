package dev.marzahn.gloriana.ui.rendering.pipeline

data class CssDeclaration(
  val property: String,
  val value: String,
)

private val ImportantSuffix = Regex("""\s*!important\s*$""", RegexOption.IGNORE_CASE)
private val UnsupportedCssFunction = Regex("""\b(?:url|var|calc|expression)\s*\(""", RegexOption.IGNORE_CASE)
private val RelativeFontSize = Regex(
  """^(?:(?:\d+(?:\.\d+)?|\.\d+)(?:em|rem|%)|smaller|larger)$""",
  RegexOption.IGNORE_CASE,
)

object CssDeclarations {
  fun parse(style: String): List<CssDeclaration>? {
    val nonBlank = stripComments(style)
      ?.let(::splitDeclarations)
      ?.map(String::trim)
      ?.filter(String::isNotEmpty)
      ?: return null
    val parsed = nonBlank.mapNotNull(::parseDeclaration)
    return parsed.takeIf { it.size == nonBlank.size }
  }

  fun isRelativeFontSize(value: String): Boolean = RelativeFontSize.matches(value.trim())
}

private fun parseDeclaration(segment: String): CssDeclaration? {
  val colon = segment.indexOf(':')
  if (colon <= 0) return null
  val property = segment.substring(0, colon).trim().lowercase()
  val value = segment.substring(colon + 1).replace(ImportantSuffix, "").trim()
  val invalid = property.isEmpty() || value.isEmpty() || UnsupportedCssFunction.containsMatchIn(value)
  return if (invalid) null else CssDeclaration(property = property, value = value)
}

private fun stripComments(style: String): String? {
  val out = StringBuilder(style.length)
  var index = 0
  while (index < style.length) {
    val next = style.indexOf("/*", startIndex = index)
    if (next < 0) {
      out.append(style, index, style.length)
      break
    }
    out.append(style, index, next)
    val close = style.indexOf("*/", startIndex = next + 2)
    if (close < 0) return null
    out.append(' ')
    index = close + 2
  }
  return out.toString()
}

private class DeclarationSplitter {
  val parts = mutableListOf<String>()
  private val current = StringBuilder()
  private var quote: Char? = null
  private var parenDepth = 0

  fun feed(ch: Char): Boolean {
    val valid = when {
      quote != null -> {
        if (ch == quote) quote = null
        current.append(ch)
        true
      }
      ch == '\'' || ch == '"' -> {
        quote = ch
        current.append(ch)
        true
      }
      ch == '(' -> {
        parenDepth++
        current.append(ch)
        true
      }
      ch == ')' -> {
        parenDepth--
        current.append(ch)
        parenDepth >= 0
      }
      ch == ';' && parenDepth == 0 -> {
        parts += current.toString()
        current.clear()
        true
      }
      else -> {
        current.append(ch)
        true
      }
    }
    return valid
  }

  fun finish(): List<String>? {
    if (quote != null || parenDepth != 0) return null
    parts += current.toString()
    return parts
  }
}

private fun splitDeclarations(style: String): List<String>? {
  val splitter = DeclarationSplitter()
  for (ch in style) {
    if (!splitter.feed(ch)) return null
  }
  return splitter.finish()
}
