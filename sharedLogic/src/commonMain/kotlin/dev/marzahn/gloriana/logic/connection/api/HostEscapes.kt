package dev.marzahn.gloriana.logic.connection.api

private const val HEX_RADIX = 16
private const val JSON_CODE_DIGITS = 4
private const val PERCENT_BYTE_LENGTH = 3
private const val UTF8_MAX_BYTES = 4
private const val REPLACEMENT_CHARACTER = '\uFFFD'

internal const val LONGEST_ASCII_ESCAPE = 6
internal const val LONGEST_ESCAPE = PERCENT_BYTE_LENGTH * UTF8_MAX_BYTES

private val jsonShortEscapes = mapOf(
  '"' to '"',
  '\\' to '\\',
  '/' to '/',
  'b' to '\b',
  'f' to '\u000C',
  'n' to '\n',
  'r' to '\r',
  't' to '\t',
)

internal class HostCharacter(val character: Char, val end: Int)

internal fun escapeAt(text: String, start: Int): HostCharacter? = when (text.getOrNull(start)) {
  '\\' -> jsonEscapeAt(text, start)
  '%' -> percentEscapeAt(text, start)
  else -> null
}

internal fun literalAt(text: String, start: Int): HostCharacter? =
  text.getOrNull(start)?.let { HostCharacter(it, start + 1) }

internal fun readCharacterAt(text: String, start: Int): Char? =
  (escapeAt(text, start) ?: literalAt(text, start))?.character

private fun jsonEscapeAt(text: String, start: Int): HostCharacter? {
  val kind = start + 1
  return if (text.getOrNull(kind) == 'u') {
    hexAt(text, kind + 1, JSON_CODE_DIGITS)?.let { HostCharacter(it.toChar(), kind + 1 + JSON_CODE_DIGITS) }
  } else {
    jsonShortEscapes[text.getOrNull(kind)]?.let { HostCharacter(it, kind + 1) }
  }
}

private fun percentEscapeAt(text: String, start: Int): HostCharacter? {
  val bytes = generateSequence(start) { it + PERCENT_BYTE_LENGTH }
    .take(UTF8_MAX_BYTES)
    .map { percentByteAt(text, it) }
    .takeWhile { it != null }
    .filterNotNull()
    .toList()
    .toByteArray()
  val character = bytes.decodeToString().firstOrNull()?.takeUnless { it == REPLACEMENT_CHARACTER }
  return character?.let {
    val byteCount = if (it.isSurrogate()) UTF8_MAX_BYTES else it.toString().encodeToByteArray().size
    HostCharacter(it, start + byteCount * PERCENT_BYTE_LENGTH)
  }
}

private fun percentByteAt(text: String, start: Int): Byte? =
  if (text.getOrNull(start) == '%') hexAt(text, start + 1, PERCENT_BYTE_LENGTH - 1)?.toByte() else null

private fun hexAt(text: String, start: Int, digits: Int): Int? =
  text.drop(start, digits).takeIf { hex -> hex.length == digits && hex.all { it.digitToIntOrNull(HEX_RADIX) != null } }
    ?.toInt(HEX_RADIX)

private fun String.drop(start: Int, taking: Int): String =
  substring(start.coerceAtMost(length), (start + taking).coerceAtMost(length))
