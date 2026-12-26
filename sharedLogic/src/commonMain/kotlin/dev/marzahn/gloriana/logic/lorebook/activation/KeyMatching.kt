package dev.marzahn.gloriana.logic.lorebook.activation

import dev.marzahn.gloriana.logic.lorebook.KeyLogic
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.template.engine.RegexOutcome
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue

private const val DEFAULT_CASE_SENSITIVE = false
private const val DEFAULT_MATCH_WHOLE_WORDS = true

internal val ALL_KEY_REGEXES_LIMIT: Duration = 1.seconds

private val KEY_REGEX_LIMIT = 5.milliseconds
private val KEY_REGEX_RETRY_LIMIT = 20.milliseconds
private val keptForFirstTries = ALL_KEY_REGEXES_LIMIT / 2

private val regexShaped = Regex("^/([\\w\\W]+?)/([gimsuy]*)$")
private val unescapedSlash = Regex("(^|[^\\\\])/")

fun interface KeyRegex {
  suspend fun firstMatch(pattern: String, flags: String, text: String, limit: Duration): ScriptResult<RegexOutcome>
}

@Serializable
sealed interface KeyFailure {
  @Serializable
  @SerialName("threw")
  data class Threw(val message: String) : KeyFailure

  @Serializable
  @SerialName("outOfTime")
  data object OutOfTime : KeyFailure

  @Serializable
  @SerialName("outOfMemory")
  data object OutOfMemory : KeyFailure
}

data class FailedKey(val entryName: String, val lorebookName: String, val key: String, val failure: KeyFailure)

private data class RegexCall(val pattern: String, val flags: String, val text: String)

internal class KeyReading(
  val expand: (String) -> String,
  private val regex: KeyRegex,
  private val clock: TimeSource,
) {
  private val results = HashMap<RegexCall, ScriptResult<RegexOutcome>>()
  private var timeLeft = ALL_KEY_REGEXES_LIMIT

  suspend fun firstMatch(pattern: String, flags: String, text: String): ScriptResult<RegexOutcome> {
    val call = RegexCall(pattern, flags, text)
    return results.getOrPut(call) { retriedWhenOutOfTime(call) }
  }

  private suspend fun retriedWhenOutOfTime(call: RegexCall): ScriptResult<RegexOutcome> {
    val first = tried(call, KEY_REGEX_LIMIT)
    val retries = first == ScriptResult.OutOfTime && timeLeft > keptForFirstTries
    return if (retries) tried(call, KEY_REGEX_RETRY_LIMIT) else first
  }

  private suspend fun tried(call: RegexCall, limit: Duration): ScriptResult<RegexOutcome> {
    val allowed = minOf(limit, timeLeft)
    if (!allowed.isPositive()) return ScriptResult.OutOfTime
    val (result, took) = clock.measureTimedValue { regex.firstMatch(call.pattern, call.flags, call.text, allowed) }
    timeLeft -= minOf(took, allowed)
    return result
  }
}

private enum class KeyHit { Found, Absent, Failed }

private class KeyPattern(val pattern: String, val flags: String)

internal class KeyMatcher(
  private val fields: LorebookEntryFields,
  private val scanText: String,
  private val reading: KeyReading,
  private val failed: (key: String, failure: KeyFailure) -> Unit,
) {
  private val caseSensitive = fields.caseSensitive ?: DEFAULT_CASE_SENSITIVE
  private val wholeWords = fields.matchWholeWords ?: DEFAULT_MATCH_WHOLE_WORDS
  private val haystack = scanText.transformed()

  suspend fun matchedKeys(): List<String>? {
    val primary = fields.keys.firstOrNull { expandedHit(it) == KeyHit.Found } ?: return null
    val secondaries = fields.secondaryKeys
    val confirming = if (fields.selective && secondaries.isNotEmpty()) secondaryMatch(secondaries) else emptyList()
    return confirming?.let { listOf(primary) + it }
  }

  suspend fun score(): Int = when {
    fields.keys.isEmpty() -> 0
    fields.secondaryKeys.isEmpty() -> foundAmong(fields.keys)
    else -> withSecondaries(foundAmong(fields.keys), foundAmong(fields.secondaryKeys))
  }

  private suspend fun foundAmong(keys: List<String>): Int = keys.count { hit(it, it) == KeyHit.Found }

  private fun withSecondaries(primary: Int, secondary: Int): Int = when (fields.keyLogic) {
    KeyLogic.AndAny -> primary + secondary
    KeyLogic.AndAll -> if (secondary == fields.secondaryKeys.size) primary + secondary else primary
    KeyLogic.NotAny, KeyLogic.NotAll -> primary
  }

  private suspend fun secondaryMatch(secondaries: List<String>): List<String>? = when (fields.keyLogic) {
    KeyLogic.AndAny -> secondaries.firstOrNull { expandedHit(it) == KeyHit.Found }?.let(::listOf)
    KeyLogic.NotAll -> if (secondaries.any { expandedHit(it) == KeyHit.Absent }) emptyList() else null
    KeyLogic.NotAny -> if (secondaries.allHit(KeyHit.Absent, ::expandedHit)) emptyList() else null
    KeyLogic.AndAll -> if (secondaries.allHit(KeyHit.Found, ::expandedHit)) secondaries else null
  }

  private suspend fun expandedHit(key: String): KeyHit {
    val expanded = reading.expand(key)
    return if (expanded.isEmpty()) KeyHit.Absent else hit(key, expanded.trim())
  }

  private suspend fun hit(key: String, needle: String): KeyHit {
    val regex = needle.keyPattern() ?: return plainHit(needle)
    return when (val result = reading.firstMatch(regex.pattern, regex.flags, scanText)) {
      is ScriptResult.Value -> when (result.value) {
        is RegexOutcome.Match -> KeyHit.Found
        RegexOutcome.NoMatch -> KeyHit.Absent
        is RegexOutcome.InvalidPattern -> plainHit(needle)
      }
      is ScriptResult.Failed -> failing(key, result.asFailure())
      ScriptResult.OutOfTime -> failing(key, KeyFailure.OutOfTime)
      ScriptResult.OutOfMemory -> failing(key, KeyFailure.OutOfMemory)
    }
  }

  private fun failing(key: String, failure: KeyFailure): KeyHit {
    failed(key, failure)
    return KeyHit.Failed
  }

  private fun plainHit(needle: String): KeyHit = if (found(needle.transformed())) KeyHit.Found else KeyHit.Absent

  private fun found(needle: String): Boolean = when {
    !wholeWords || needle.any(Char::isWhitespace) -> needle in haystack
    else -> haystack.hasWholeWord(needle)
  }

  private fun String.transformed(): String = if (caseSensitive) this else lowercase()
}

private suspend fun List<String>.allHit(wanted: KeyHit, hit: suspend (String) -> KeyHit): Boolean =
  map { hit(it) }.all { it == wanted }

private fun ScriptResult.Failed.asFailure(): KeyFailure = KeyFailure.Threw(message.lineSequence().first())

private fun String.keyPattern(): KeyPattern? = regexShaped.find(this)
  ?.takeUnless { unescapedSlash.containsMatchIn(it.groupValues[1]) }
  ?.let { KeyPattern(it.groupValues[1].replaceFirst("\\/", "/"), it.groupValues[2]) }

private fun String.hasWholeWord(word: String): Boolean =
  generateSequence(indexOf(word).takeIf { it >= 0 }) { indexOf(word, it + 1).takeIf { next -> next >= 0 } }
    .any { start -> !isWordCharAt(start - 1) && !isWordCharAt(start + word.length) }

private fun String.isWordCharAt(index: Int): Boolean = getOrNull(index)?.isAsciiWordChar() ?: false

private fun Char.isAsciiWordChar(): Boolean = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '_'
