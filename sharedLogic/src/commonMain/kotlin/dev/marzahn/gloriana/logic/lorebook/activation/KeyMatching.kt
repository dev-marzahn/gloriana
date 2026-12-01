package dev.marzahn.gloriana.logic.lorebook.activation

import dev.marzahn.gloriana.logic.lorebook.KeyLogic
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields

private const val DEFAULT_CASE_SENSITIVE = false
private const val DEFAULT_MATCH_WHOLE_WORDS = true

private val regexShaped = Regex("^/([\\w\\W]+?)/([gimsuy]*)$")
private val unescapedSlash = Regex("(^|[^\\\\])/")

internal class KeyMatcher(
  private val fields: LorebookEntryFields,
  scanText: String,
  private val expand: (String) -> String,
) {
  private val caseSensitive = fields.caseSensitive ?: DEFAULT_CASE_SENSITIVE
  private val wholeWords = fields.matchWholeWords ?: DEFAULT_MATCH_WHOLE_WORDS
  private val haystack = scanText.transformed()

  fun matchedKeys(): List<String>? = fields.keys.firstOrNull(::matches)?.let { primary ->
    val secondaries = fields.secondaryKeys
    if (!fields.selective || secondaries.isEmpty()) {
      listOf(primary)
    } else {
      secondaryMatch(secondaries)?.let { listOf(primary) + it }
    }
  }

  private fun secondaryMatch(secondaries: List<String>): List<String>? = when (fields.keyLogic) {
    KeyLogic.AndAny -> secondaries.firstOrNull(::matches)?.let(::listOf)
    KeyLogic.NotAll -> emptyList<String>().takeIf { secondaries.any { !matches(it) } }
    KeyLogic.NotAny -> emptyList<String>().takeIf { secondaries.map(::matches).none { it } }
    KeyLogic.AndAll -> secondaries.takeIf { secondaries.map(::matches).all { it } }
  }

  private fun matches(key: String): Boolean {
    val expanded = expand(key)
    if (expanded.isEmpty()) return false
    val needle = expanded.trim()
    return !needle.isRegexKey() && found(needle.transformed())
  }

  private fun found(needle: String): Boolean = when {
    !wholeWords || needle.any(Char::isWhitespace) -> needle in haystack
    else -> haystack.hasWholeWord(needle)
  }

  private fun String.transformed(): String = if (caseSensitive) this else lowercase()
}

private fun String.isRegexKey(): Boolean =
  regexShaped.find(this)?.let { !unescapedSlash.containsMatchIn(it.groupValues[1]) } == true

private fun String.hasWholeWord(word: String): Boolean =
  generateSequence(indexOf(word).takeIf { it >= 0 }) { indexOf(word, it + 1).takeIf { next -> next >= 0 } }
    .any { start -> !isWordCharAt(start - 1) && !isWordCharAt(start + word.length) }

private fun String.isWordCharAt(index: Int): Boolean = getOrNull(index)?.isAsciiWordChar() ?: false

private fun Char.isAsciiWordChar(): Boolean = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '_'
