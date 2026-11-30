package dev.marzahn.gloriana.logic.prompt.macros

private const val OPEN = "{{"
private const val CLOSE = "}}"
private const val SINGLE_ARGUMENT_MARK = ":"
private const val COMMENT_NAME = "//"
private const val MAX_NESTING = 64

internal const val ARGUMENT_SEPARATOR = "::"

private val macroName = Regex("[A-Za-z][A-Za-z0-9_-]*")

internal enum class ArgumentForm(val separator: String) {
  Separated(ARGUMENT_SEPARATOR),
  Single(""),
}

internal sealed interface MacroPiece {
  class Text(val text: String) : MacroPiece

  class Call(
    val name: String,
    val opening: String,
    val form: ArgumentForm,
    val arguments: List<List<MacroPiece>>,
  ) : MacroPiece
}

internal fun macroPieces(text: String): List<MacroPiece> = MacroScanner(text).document()

private class Scanned(val call: MacroPiece.Call, val end: Int)

private class Inside(val arguments: List<List<MacroPiece>>, val end: Int)

private class MacroScanner(private val text: String) {
  fun document(): List<MacroPiece> {
    val pieces = mutableListOf<MacroPiece>()
    val plain = StringBuilder()
    var at = 0
    while (at < text.length) {
      val scanned = callAt(at, depth = 0)
      if (scanned == null) {
        plain.append(text[at])
        at++
      } else {
        pieces.flush(plain)
        pieces += scanned.call
        at = scanned.end
      }
    }
    pieces.flush(plain)
    return pieces
  }

  private fun callAt(at: Int, depth: Int): Scanned? {
    if (depth > MAX_NESTING || !opensMacro(at)) return null
    val nameStart = skipWhitespace(at + OPEN.length)
    return nameAt(nameStart)?.let { name -> callNamed(at, nameStart + name.length, name, depth) }
  }

  private fun callNamed(at: Int, nameEnd: Int, name: String, depth: Int): Scanned? {
    val markAt = skipWhitespace(nameEnd)
    val (form, argumentsStart) = when {
      text.startsWith(ARGUMENT_SEPARATOR, markAt) -> ArgumentForm.Separated to markAt + ARGUMENT_SEPARATOR.length
      text.startsWith(SINGLE_ARGUMENT_MARK, markAt) -> ArgumentForm.Single to markAt + SINGLE_ARGUMENT_MARK.length
      else -> ArgumentForm.Single to nameEnd
    }
    return insideFrom(argumentsStart, depth, form)?.let { inside ->
      val bare = argumentsStart == nameEnd && inside.arguments.single().all(MacroPiece::isBlankText)
      val openingEnd = if (bare) inside.end - CLOSE.length else argumentsStart
      val call = MacroPiece.Call(
        name = name,
        opening = text.substring(at + OPEN.length, openingEnd),
        form = form,
        arguments = if (bare) emptyList() else inside.arguments,
      )
      Scanned(call, inside.end)
    }
  }

  private fun nameAt(at: Int): String? = when {
    text.startsWith(COMMENT_NAME, at) -> COMMENT_NAME
    else -> macroName.matchAt(text, at)?.value?.takeIf { endsName(at + it.length) }
  }

  private fun endsName(at: Int): Boolean = at < text.length && text[at].let { it.isWhitespace() || it in ":|}" }

  private fun insideFrom(start: Int, depth: Int, form: ArgumentForm): Inside? {
    val arguments = mutableListOf(mutableListOf<MacroPiece>())
    val plain = StringBuilder()
    var at = start
    while (at < text.length && !text.startsWith(CLOSE, at)) {
      when {
        form == ArgumentForm.Separated && text.startsWith(ARGUMENT_SEPARATOR, at) -> {
          arguments.last().flush(plain)
          arguments += mutableListOf<MacroPiece>()
          at += ARGUMENT_SEPARATOR.length
        }
        opensMacro(at) -> {
          val nested = callAt(at, depth + 1) ?: return null
          arguments.last().flush(plain)
          arguments.last() += nested.call
          at = nested.end
        }
        else -> {
          plain.append(text[at])
          at++
        }
      }
    }
    arguments.last().flush(plain)
    return Inside(arguments, at + CLOSE.length).takeIf { at < text.length }
  }

  private fun opensMacro(at: Int): Boolean = text.startsWith(OPEN, at) && !text.startsWith("$OPEN{", at)

  private fun skipWhitespace(from: Int): Int {
    var at = from
    while (at < text.length && text[at].isWhitespace()) at++
    return at
  }
}

private fun MacroPiece.isBlankText(): Boolean = this is MacroPiece.Text && text.isBlank()

private fun MutableList<MacroPiece>.flush(plain: StringBuilder) {
  if (plain.isEmpty()) return
  add(MacroPiece.Text(plain.toString()))
  plain.clear()
}
