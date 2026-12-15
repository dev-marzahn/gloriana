package dev.marzahn.gloriana.ui.chats

private const val SUMMARY_SNIPPET_MAX_CHARS = 120
private const val SUMMARY_SNIPPET_CONTEXT_BEFORE = 30
private val WHITESPACE = Regex("\\s+")

internal fun summaryMatchSnippet(
  summaryText: String,
  query: String,
  maxChars: Int = SUMMARY_SNIPPET_MAX_CHARS,
): String {
  val folded = summaryText.trim().replace(WHITESPACE, " ")
  val matchStart = findMatchStart(folded, query.trim())
  return when {
    folded.isEmpty() -> ""
    matchStart < 0 || matchStart <= SUMMARY_SNIPPET_CONTEXT_BEFORE ->
      if (folded.length <= maxChars) folded else folded.take(maxChars).trimEnd() + "…"
    else -> {
      val rawStart = (matchStart - SUMMARY_SNIPPET_CONTEXT_BEFORE).coerceAtLeast(0)
      val spaceAfter = folded.indexOf(' ', rawStart)
      val start = if (spaceAfter in rawStart until matchStart) spaceAfter + 1 else rawStart
      val end = (start + maxChars).coerceAtMost(folded.length)
      val slice = folded.substring(start, end).trim()
      val prefix = if (start > 0) "…" else ""
      val suffix = if (end < folded.length) "…" else ""
      "$prefix$slice$suffix"
    }
  }
}

internal fun findMatchStart(text: String, needle: String): Int {
  val exact = if (needle.isEmpty()) -1 else text.indexOf(needle, ignoreCase = true)
  return when {
    needle.isEmpty() -> -1
    exact >= 0 -> exact
    else -> needle.split(WHITESPACE)
      .filter { it.isNotEmpty() }
      .mapNotNull { token -> text.indexOf(token, ignoreCase = true).takeIf { it >= 0 } }
      .minOrNull() ?: -1
  }
}
