package dev.marzahn.gloriana.ui.rendering.web.document

private const val URL_TOKEN = "url("
private const val IMAGE_SET_TOKEN = "image-set("
private const val WEBKIT_IMAGE_SET_TOKEN = "-webkit-image-set("
private const val FONT_FACE_RULE = "@font-face"
private const val IMPORT_RULE = "@import"
private const val MAX_CSS_HEX_DIGITS = 6
private const val HEX_RADIX = 16
private const val MAX_BMP_CODEPOINT = 0xFFFF
private const val SURROGATE_BASE = 0x10000
private const val HIGH_SURROGATE_BASE = 0xD800
private const val LOW_SURROGATE_BASE = 0xDC00
private const val SURROGATE_SHIFT = 10
private const val LOW_SURROGATE_MASK = 0x3FF

internal fun rewriteCssUrls(css: String, skipAtRules: Boolean, registry: RemoteImageRegistry): String =
  CssUrlScanner(css, skipAtRules, registry).rewrite()

private class CssUrlScanner(
  private val css: String,
  private val skipAtRules: Boolean,
  private val registry: RemoteImageRegistry,
) {
  private val out = StringBuilder(css.length)

  fun rewrite(): String {
    var index = 0
    while (index < css.length) {
      index = when {
        css.startsWith("/*", index) -> copyComment(index)
        css[index] == '"' || css[index] == '\'' -> copyQuoted(index)
        skipAtRules && matchesToken(index, FONT_FACE_RULE, checkAfter = true) -> copyAtRuleBlock(index)
        skipAtRules && matchesToken(index, IMPORT_RULE, checkAfter = true) -> copyAtRuleStatement(index)
        matchesToken(index, URL_TOKEN, checkBefore = true) -> copyUrlCall(index)
        matchesToken(index, IMAGE_SET_TOKEN, checkBefore = true) -> copyImageSetCall(index, IMAGE_SET_TOKEN.length)
        matchesToken(index, WEBKIT_IMAGE_SET_TOKEN, checkBefore = true) ->
          copyImageSetCall(index, WEBKIT_IMAGE_SET_TOKEN.length)
        else -> {
          out.append(css[index])
          index + 1
        }
      }
    }
    return out.toString()
  }

  private fun matchesToken(
    index: Int,
    token: String,
    checkBefore: Boolean = false,
    checkAfter: Boolean = false,
  ): Boolean {
    val matched = css.regionMatches(index, token, 0, token.length, ignoreCase = true)
    val beforeOk = !checkBefore || index == 0 || !isCssIdentChar(css[index - 1])
    val after = index + token.length
    val afterOk = !checkAfter || after >= css.length || !isCssIdentChar(css[after])
    return matched && beforeOk && afterOk
  }

  private fun copyComment(start: Int): Int {
    val end = css.indexOf("*/", start + 2)
    val after = if (end == -1) css.length else end + 2
    out.append(css, start, after)
    return after
  }

  private fun copyQuoted(start: Int): Int {
    val end = quotedStringEnd(css, start)
    out.append(css, start, end)
    return end
  }

  private fun copyAtRuleBlock(start: Int): Int {
    var index = start
    var depth = 0
    var sawBrace = false
    while (index < css.length) {
      when {
        css.startsWith("/*", index) -> index = copyComment(index)
        css[index] == '"' || css[index] == '\'' -> index = copyQuoted(index)
        css[index] == '{' -> {
          depth++
          sawBrace = true
          out.append(css[index])
          index++
        }
        css[index] == '}' -> {
          out.append(css[index])
          index++
          if (depth > 0) depth--
          if (sawBrace && depth == 0) return index
        }
        else -> {
          out.append(css[index])
          index++
        }
      }
    }
    return index
  }

  private fun copyAtRuleStatement(start: Int): Int {
    var index = start
    while (index < css.length) {
      when {
        css.startsWith("/*", index) -> index = copyComment(index)
        css[index] == '"' || css[index] == '\'' -> index = copyQuoted(index)
        css[index] == ';' -> {
          out.append(css[index])
          return index + 1
        }
        else -> {
          out.append(css[index])
          index++
        }
      }
    }
    return index
  }

  private fun copyImageSetCall(start: Int, tokenLength: Int): Int {
    out.append(css, start, start + tokenLength)
    var index = start + tokenLength
    var depth = 1
    while (index < css.length && depth > 0) {
      index = when {
        css.startsWith("/*", index) -> copyComment(index)
        matchesToken(index, URL_TOKEN, checkBefore = true) -> copyUrlCall(index)
        (css[index] == '"' || css[index] == '\'') && depth == 1 -> copyImageSetString(index)
        css[index] == '"' || css[index] == '\'' -> copyQuoted(index)
        else -> {
          val ch = css[index]
          if (ch == '(') depth++ else if (ch == ')') depth--
          out.append(ch)
          index + 1
        }
      }
    }
    return index
  }

  private fun copyImageSetString(start: Int): Int {
    val end = quotedStringEnd(css, start)
    val rawValue = if (end > start + 1 && css[end - 1] == css[start]) {
      unescapeCssString(css.substring(start + 1, end - 1))
    } else {
      null
    }
    val rewritten = rawValue?.let(registry::register)
    if (rewritten != null) {
      out.append('"').append(rewritten).append('"')
    } else {
      out.append(css, start, end)
    }
    return end
  }

  private fun copyUrlCall(start: Int): Int {
    var index = start + URL_TOKEN.length
    while (index < css.length && css[index].isAsciiWhitespace()) index++
    val extracted = when {
      index >= css.length -> null
      css[index] == '"' || css[index] == '\'' -> extractQuotedUrl(css, index)
      else -> css.indexOf(')', index).takeIf { it != -1 }?.let { close ->
        ExtractedUrl(url = css.substring(index, close).trim(), afterCloseParen = close + 1)
      }
    }
    return if (extracted == null) {
      val fallbackEnd = minOf(css.length, start + URL_TOKEN.length)
      out.append(css, start, fallbackEnd)
      fallbackEnd
    } else {
      val rewritten = registry.register(extracted.url)
      if (rewritten != null) {
        out.append("url(\"").append(rewritten).append("\")")
      } else {
        out.append(css, start, extracted.afterCloseParen)
      }
      extracted.afterCloseParen
    }
  }
}

private data class ExtractedUrl(val url: String, val afterCloseParen: Int)

private fun quotedStringEnd(css: String, start: Int): Int {
  val quote = css[start]
  var index = start + 1
  while (index < css.length) {
    val ch = css[index]
    if (ch == '\\' && index + 1 < css.length) {
      index += 2
    } else if (ch == quote) {
      return index + 1
    } else {
      index++
    }
  }
  return index
}

private fun extractQuotedUrl(css: String, quoteStart: Int): ExtractedUrl? {
  val end = quotedStringEnd(css, quoteStart)
  val closed = end > quoteStart + 1 && css[end - 1] == css[quoteStart]
  var index = end
  while (index < css.length && css[index].isAsciiWhitespace()) index++
  return if (closed && index < css.length && css[index] == ')') {
    ExtractedUrl(url = unescapeCssString(css.substring(quoteStart + 1, end - 1)), afterCloseParen = index + 1)
  } else {
    null
  }
}

private fun unescapeCssString(raw: String): String {
  if ('\\' !in raw) return raw
  val out = StringBuilder(raw.length)
  var index = 0
  while (index < raw.length) {
    if (raw[index] == '\\' && index + 1 < raw.length) {
      index = appendCssEscape(raw, index + 1, out)
    } else {
      out.append(raw[index])
      index++
    }
  }
  return out.toString()
}

private fun appendCssEscape(raw: String, start: Int, out: StringBuilder): Int {
  var hexEnd = start
  val limit = minOf(raw.length, start + MAX_CSS_HEX_DIGITS)
  while (hexEnd < limit && isHexDigit(raw[hexEnd])) hexEnd++
  return if (hexEnd == start) {
    out.append(raw[start])
    start + 1
  } else {
    val codePoint = raw.substring(start, hexEnd).toInt(HEX_RADIX)
    appendCodePoint(codePoint, out)
    if (hexEnd < raw.length && raw[hexEnd].isAsciiWhitespace()) hexEnd + 1 else hexEnd
  }
}

private fun appendCodePoint(codePoint: Int, out: StringBuilder) {
  if (codePoint <= MAX_BMP_CODEPOINT) {
    out.append(codePoint.toChar())
  } else {
    val offset = codePoint - SURROGATE_BASE
    out.append((HIGH_SURROGATE_BASE + (offset ushr SURROGATE_SHIFT)).toChar())
    out.append((LOW_SURROGATE_BASE + (offset and LOW_SURROGATE_MASK)).toChar())
  }
}

private fun isCssIdentChar(ch: Char): Boolean =
  ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' || ch == '_'

private fun isHexDigit(ch: Char): Boolean =
  ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'
