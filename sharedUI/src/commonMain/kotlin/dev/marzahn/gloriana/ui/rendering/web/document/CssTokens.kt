package dev.marzahn.gloriana.ui.rendering.web.document

private const val MAX_CSS_HEX_DIGITS = 6
private const val HEX_RADIX = 16
private const val NON_ASCII_START = 0x80
private const val MAX_BMP_CODEPOINT = 0xFFFF
private const val SURROGATE_BASE = 0x10000
private const val HIGH_SURROGATE_BASE = 0xD800
private const val LOW_SURROGATE_BASE = 0xDC00
private const val MAX_SURROGATE = 0xDFFF
private const val MAX_UNICODE_CODEPOINT = 0x10FFFF
private const val SURROGATE_SHIFT = 10
private const val LOW_SURROGATE_MASK = 0x3FF
private const val REPLACEMENT_CHAR = '\uFFFD'
private const val ASCII_CASE_DELTA = 'a'.code - 'A'.code

internal data class CssIdent(val value: String, val end: Int)

internal object CssTokens {
  fun isIdentStart(css: String, index: Int): Boolean =
    isCssIdentChar(css[index]) || isValidEscape(css, index)

  fun readIdent(css: String, start: Int): CssIdent {
    var out: StringBuilder? = null
    var index = start
    while (index < css.length) {
      index = when {
        isCssIdentChar(css[index]) -> {
          out?.append(css[index])
          index + 1
        }
        isValidEscape(css, index) -> {
          val buffer = out ?: StringBuilder().also {
            it.append(css, start, index)
            out = it
          }
          appendEscape(css, index + 1, buffer)
        }
        else -> break
      }
    }
    return CssIdent(value = out?.toString() ?: css.substring(start, index), end = index)
  }

  fun unescapeString(raw: String): String {
    if ('\\' !in raw) return raw
    val out = StringBuilder(raw.length)
    var index = 0
    while (index < raw.length) {
      if (raw[index] == '\\' && index + 1 < raw.length) {
        index = if (isNewline(raw[index + 1])) {
          afterNewline(raw, index + 1)
        } else {
          appendEscape(raw, index + 1, out)
        }
      } else {
        out.append(raw[index])
        index++
      }
    }
    return out.toString()
  }

  fun appendEscape(source: String, start: Int, out: StringBuilder?): Int {
    var hexEnd = start
    val limit = minOf(source.length, start + MAX_CSS_HEX_DIGITS)
    while (hexEnd < limit && isHexDigit(source[hexEnd])) hexEnd++
    return if (hexEnd == start) {
      out?.append(source[start])
      start + 1
    } else {
      if (out != null) {
        appendCodePoint(source.substring(start, hexEnd).toInt(HEX_RADIX), out)
      }
      afterOptionalWhitespace(source, hexEnd)
    }
  }

  fun isValidEscape(source: String, index: Int): Boolean =
    source[index] == '\\' && index + 1 < source.length && !isNewline(source[index + 1])

  fun isNewline(ch: Char): Boolean = ch == '\n' || ch == '\r' || ch == '\u000C'

  fun afterNewline(source: String, index: Int): Int =
    if (source[index] == '\r' && index + 1 < source.length && source[index + 1] == '\n') {
      index + 2
    } else {
      index + 1
    }

  fun equalsAsciiIgnoreCase(a: String, b: String): Boolean =
    a.length == b.length && a.indices.all { i ->
      a[i] == b[i] || a[i].asciiLowercase() == b[i].asciiLowercase()
    }

  private fun afterOptionalWhitespace(source: String, index: Int): Int = when {
    index >= source.length || !source[index].isAsciiWhitespace() -> index
    isNewline(source[index]) -> afterNewline(source, index)
    else -> index + 1
  }

  private fun appendCodePoint(codePoint: Int, out: StringBuilder) {
    when {
      codePoint == 0 || codePoint in HIGH_SURROGATE_BASE..MAX_SURROGATE || codePoint > MAX_UNICODE_CODEPOINT ->
        out.append(REPLACEMENT_CHAR)
      codePoint <= MAX_BMP_CODEPOINT ->
        out.append(codePoint.toChar())
      else -> {
        val offset = codePoint - SURROGATE_BASE
        out.append((HIGH_SURROGATE_BASE + (offset ushr SURROGATE_SHIFT)).toChar())
        out.append((LOW_SURROGATE_BASE + (offset and LOW_SURROGATE_MASK)).toChar())
      }
    }
  }
}

private fun isCssIdentChar(ch: Char): Boolean =
  ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' || ch == '_' || ch.code >= NON_ASCII_START

private fun isHexDigit(ch: Char): Boolean =
  ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'

private fun Char.asciiLowercase(): Char =
  if (this in 'A'..'Z') (code + ASCII_CASE_DELTA).toChar() else this
