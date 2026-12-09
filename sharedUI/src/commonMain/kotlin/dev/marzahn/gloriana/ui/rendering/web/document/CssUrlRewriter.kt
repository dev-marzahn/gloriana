package dev.marzahn.gloriana.ui.rendering.web.document

private const val URL_FUNCTION = "url"
private const val IMAGE_SET_FUNCTION = "image-set"
private const val WEBKIT_IMAGE_SET_FUNCTION = "-webkit-image-set"
private const val FONT_FACE_AT_RULE = "font-face"
private const val IMPORT_AT_RULE = "import"

private enum class CssFunction {
  Url,
  ImageSet,
  Other,
}

private enum class CssAtRule {
  FontFace,
  Import,
  Other,
}

private sealed interface UrlArgument {
  val afterEnd: Int

  data class Valid(val url: String, override val afterEnd: Int) : UrlArgument

  data class Bad(override val afterEnd: Int) : UrlArgument
}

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
        skipAtRules && css[index] == '@' -> copyAtKeyword(index)
        CssTokens.isIdentStart(css, index) -> copyIdentOrFunction(index, allowImageSet = true)
        else -> {
          out.append(css[index])
          index + 1
        }
      }
    }
    return out.toString()
  }

  private fun copyAtKeyword(start: Int): Int {
    val identStart = start + 1
    if (identStart >= css.length || !CssTokens.isIdentStart(css, identStart)) {
      out.append(css[start])
      return identStart
    }
    val ident = CssTokens.readIdent(css, identStart)
    return when (classifyAtRule(ident.value)) {
      CssAtRule.FontFace -> copyAtRuleBlock(start)
      CssAtRule.Import -> copyAtRuleStatement(start)
      CssAtRule.Other -> {
        out.append(css, start, ident.end)
        ident.end
      }
    }
  }

  private fun copyIdentOrFunction(start: Int, allowImageSet: Boolean): Int {
    val ident = CssTokens.readIdent(css, start)
    val function = if (ident.end < css.length && css[ident.end] == '(') {
      classifyFunction(ident.value)
    } else {
      CssFunction.Other
    }
    return when {
      function == CssFunction.Url -> copyUrlCall(start, ident.end)
      function == CssFunction.ImageSet && allowImageSet -> copyImageSetCall(start, ident.end)
      else -> {
        out.append(css, start, ident.end)
        ident.end
      }
    }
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

  private fun copyImageSetCall(start: Int, openParenIndex: Int): Int {
    out.append(css, start, openParenIndex + 1)
    var index = openParenIndex + 1
    var depth = 1
    while (index < css.length && depth > 0) {
      index = when {
        css.startsWith("/*", index) -> copyComment(index)
        CssTokens.isIdentStart(css, index) -> copyIdentOrFunction(index, allowImageSet = false)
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
      CssTokens.unescapeString(css.substring(start + 1, end - 1))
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

  private fun copyUrlCall(start: Int, openParenIndex: Int): Int {
    var index = openParenIndex + 1
    while (index < css.length && css[index].isAsciiWhitespace()) index++
    val argument = when {
      index >= css.length -> null
      css[index] == '"' || css[index] == '\'' -> extractQuotedUrl(css, index)
      else -> extractUnquotedUrl(css, index)
    }
    return when (argument) {
      null -> {
        val fallbackEnd = openParenIndex + 1
        out.append(css, start, fallbackEnd)
        fallbackEnd
      }
      is UrlArgument.Bad -> {
        out.append(css, start, argument.afterEnd)
        argument.afterEnd
      }
      is UrlArgument.Valid -> {
        val rewritten = registry.register(argument.url)
        if (rewritten != null) {
          out.append("url(\"").append(rewritten).append("\")")
        } else {
          out.append(css, start, argument.afterEnd)
        }
        argument.afterEnd
      }
    }
  }
}

private fun classifyFunction(name: String): CssFunction = when {
  CssTokens.equalsAsciiIgnoreCase(name, URL_FUNCTION) -> CssFunction.Url
  CssTokens.equalsAsciiIgnoreCase(name, IMAGE_SET_FUNCTION) ||
    CssTokens.equalsAsciiIgnoreCase(name, WEBKIT_IMAGE_SET_FUNCTION) -> CssFunction.ImageSet
  else -> CssFunction.Other
}

private fun classifyAtRule(name: String): CssAtRule = when {
  CssTokens.equalsAsciiIgnoreCase(name, FONT_FACE_AT_RULE) -> CssAtRule.FontFace
  CssTokens.equalsAsciiIgnoreCase(name, IMPORT_AT_RULE) -> CssAtRule.Import
  else -> CssAtRule.Other
}

private fun quotedStringEnd(css: String, start: Int): Int {
  val quote = css[start]
  var index = start + 1
  while (index < css.length) {
    val ch = css[index]
    if (ch == '\\' && index + 1 < css.length) {
      index = if (CssTokens.isNewline(css[index + 1])) CssTokens.afterNewline(css, index + 1) else index + 2
    } else if (ch == quote) {
      return index + 1
    } else {
      index++
    }
  }
  return index
}

private fun extractQuotedUrl(css: String, quoteStart: Int): UrlArgument.Valid? {
  val end = quotedStringEnd(css, quoteStart)
  val closed = end > quoteStart + 1 && css[end - 1] == css[quoteStart]
  val afterCloseParen = if (closed) closingParenAfterWhitespace(css, end) else null
  return afterCloseParen?.let { after ->
    UrlArgument.Valid(
      url = CssTokens.unescapeString(css.substring(quoteStart + 1, end - 1)),
      afterEnd = after,
    )
  }
}

private fun extractUnquotedUrl(css: String, start: Int): UrlArgument {
  val out = StringBuilder()
  var index = start
  while (index < css.length) {
    val ch = css[index]
    val terminal = when {
      ch == ')' -> UrlArgument.Valid(url = out.toString(), afterEnd = index + 1)
      ch.isAsciiWhitespace() -> closingParenAfterWhitespace(css, index)?.let { after ->
        UrlArgument.Valid(url = out.toString(), afterEnd = after)
      } ?: UrlArgument.Bad(afterEnd = consumeBadUrlRemnants(css, index))
      ch in "\"'(" -> UrlArgument.Bad(afterEnd = consumeBadUrlRemnants(css, index + 1))
      ch == '\\' && !CssTokens.isValidEscape(css, index) ->
        UrlArgument.Bad(afterEnd = consumeBadUrlRemnants(css, index + 1))
      else -> null
    }
    if (terminal != null) return terminal
    index = if (ch == '\\') {
      CssTokens.appendEscape(css, index + 1, out)
    } else {
      out.append(ch)
      index + 1
    }
  }
  return UrlArgument.Bad(afterEnd = css.length)
}

private fun consumeBadUrlRemnants(css: String, start: Int): Int {
  var index = start
  while (index < css.length) {
    when {
      css[index] == ')' -> return index + 1
      CssTokens.isValidEscape(css, index) -> index = CssTokens.appendEscape(css, index + 1, out = null)
      else -> index++
    }
  }
  return css.length
}

private fun closingParenAfterWhitespace(css: String, start: Int): Int? {
  var index = start
  while (index < css.length && css[index].isAsciiWhitespace()) index++
  return if (index < css.length && css[index] == ')') index + 1 else null
}
