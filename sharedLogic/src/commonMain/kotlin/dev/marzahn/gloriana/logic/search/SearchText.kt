package dev.marzahn.gloriana.logic.search

private val WHITESPACE = Regex("\\s+")

private const val HIGH_SURROGATE_BASE = 0xD800
private const val LOW_SURROGATE_BASE = 0xDC00
private const val SUPPLEMENTARY_BASE = 0x10000
private const val SURROGATE_SHIFT = 10

internal sealed interface ParsedSearchText {
  data object Empty : ParsedSearchText

  data object NoMatch : ParsedSearchText

  data class Fts(val matchExpression: String) : ParsedSearchText

  data class Substring(val terms: List<String>) : ParsedSearchText
}

internal fun splitSearchTerms(raw: String): List<String> =
  raw.trim().takeIf { it.isNotEmpty() }?.split(WHITESPACE)?.filter { it.isNotEmpty() }.orEmpty()

internal fun parseSearchText(raw: String): ParsedSearchText {
  val terms = splitSearchTerms(raw)
  val searchableTerms = terms.filter { term -> term.any { it.isLetterOrDigit() } }
  return when {
    terms.isEmpty() -> ParsedSearchText.Empty
    searchableTerms.isEmpty() -> ParsedSearchText.NoMatch
    containsCjk(raw) -> ParsedSearchText.Substring(searchableTerms)
    else -> ParsedSearchText.Fts(
      searchableTerms.joinToString(" ") { term ->
        val cleaned = term.replace("\"", " ").trim()
        "\"$cleaned*\""
      },
    )
  }
}

internal fun likePattern(term: String): String {
  val escaped = buildString(term.length) {
    for (ch in term) {
      if (ch == '\\' || ch == '%' || ch == '_') append('\\')
      append(ch)
    }
  }
  return "%$escaped%"
}

internal fun containsCjk(text: String): Boolean {
  var index = 0
  while (index < text.length) {
    val first = text[index]
    val codePoint = if (first.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()) {
      index += 2
      ((first.code - HIGH_SURROGATE_BASE) shl SURROGATE_SHIFT) +
        (text[index - 1].code - LOW_SURROGATE_BASE) +
        SUPPLEMENTARY_BASE
    } else {
      index += 1
      first.code
    }
    if (isCjkCodePoint(codePoint)) return true
  }
  return false
}

@Suppress("MagicNumber")
private fun isCjkCodePoint(codePoint: Int): Boolean =
  codePoint in 0x3040..0x309F ||
    codePoint in 0x30A0..0x30FF ||
    codePoint in 0x31F0..0x31FF ||
    codePoint in 0xFF66..0xFF9F ||
    codePoint in 0x3400..0x4DBF ||
    codePoint in 0x4E00..0x9FFF ||
    codePoint in 0xF900..0xFAFF ||
    codePoint in 0x1100..0x11FF ||
    codePoint in 0x3130..0x318F ||
    codePoint in 0xAC00..0xD7AF ||
    codePoint in 0x20000..0x3FFFF
