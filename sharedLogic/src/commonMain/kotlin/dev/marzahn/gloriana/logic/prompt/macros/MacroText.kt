package dev.marzahn.gloriana.logic.prompt.macros

private const val OPEN = "{{"
private const val CLOSE = "}}"
private const val SINGLE_ARGUMENT_MARK = ":"
private const val COMMENT_NAME = "//"
private const val KEEPS_WHITESPACE_FLAG = '#'
private const val CLOSES_FLAG = '/'
private const val MAX_NESTING = 64
private const val CONDITION_NAME = "if"
private const val ELSE_NAME = "else"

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
    val writtenArguments: List<String>,
    val keepsWhitespace: Boolean,
    val closes: Boolean,
  ) : MacroPiece

  class Block(val opener: Call, val content: String, val closing: String) : MacroPiece
}

internal fun macroPieces(text: String, opensBlock: (MacroPiece.Call) -> Boolean): List<MacroPiece> =
  MacroScanner(text, opensBlock).document()

internal class ConditionBranches(val shown: String, val otherwise: String?)

internal fun String.conditionBranches(): ConditionBranches {
  var depth = 0
  MacroScanner(this, opensBlock = { false }).topLevel().forEach { located ->
    val call = located.piece as? MacroPiece.Call ?: return@forEach
    when {
      call.name == CONDITION_NAME && call.closes -> depth--
      call.name == CONDITION_NAME && call.arguments.size == 1 -> depth++
      call.name == ELSE_NAME && depth == 0 ->
        return ConditionBranches(substring(0, located.start), substring(located.end))
    }
  }
  return ConditionBranches(this, otherwise = null)
}

private class Located(val piece: MacroPiece, val start: Int, val end: Int)

private class Run(val pieces: List<Located>, val start: Int, val end: Int)

private class Inside(val arguments: List<List<MacroPiece>>, val written: List<String>, val end: Int)

private class Flags(val keepsWhitespace: Boolean, val closes: Boolean, val nameStart: Int)

private class MacroScanner(private val text: String, private val opensBlock: (MacroPiece.Call) -> Boolean) {
  private val blocks = BlockPairing(text, opensBlock)

  fun document(): List<MacroPiece> = blocks.paired(topLevel())

  fun topLevel(): List<Located> = checkNotNull(run(0, depth = 0, insideCall = false) { false }).pieces

  private fun run(start: Int, depth: Int, insideCall: Boolean, endsAt: (Int) -> Boolean): Run? {
    val pieces = mutableListOf<Located>()
    var plainStart = start
    var at = start
    while (at < text.length && !endsAt(at)) {
      val scanned = if (text.opensMacroAt(at)) callAt(at, depth) else null
      when {
        scanned != null -> {
          pieces.addPlain(plainStart, at)
          pieces += scanned
          at = scanned.end
          plainStart = at
        }
        insideCall && text.opensMacroAt(at) -> return null
        else -> at++
      }
    }
    pieces.addPlain(plainStart, at)
    return Run(pieces, start, at)
  }

  private fun MutableList<Located>.addPlain(start: Int, end: Int) {
    if (end > start) add(Located(MacroPiece.Text(text.substring(start, end)), start, end))
  }

  private fun callAt(at: Int, depth: Int): Located? {
    if (depth > MAX_NESTING) return null
    val flags = flagsFrom(text.whitespaceEnd(at + OPEN.length))
    return nameAt(flags.nameStart)?.let { name -> callNamed(at, flags, name, depth) }
  }

  private fun flagsFrom(start: Int): Flags {
    var keepsWhitespace = false
    var closes = false
    var at = start
    while (!text.startsWith(COMMENT_NAME, at) && text.getOrNull(at) in listOf(KEEPS_WHITESPACE_FLAG, CLOSES_FLAG)) {
      if (text[at] == KEEPS_WHITESPACE_FLAG) keepsWhitespace = true else closes = true
      at = text.whitespaceEnd(at + 1)
    }
    return Flags(keepsWhitespace, closes, at)
  }

  private fun callNamed(at: Int, flags: Flags, name: String, depth: Int): Located? {
    val nameEnd = flags.nameStart + name.length
    val markAt = text.whitespaceEnd(nameEnd)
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
        writtenArguments = if (bare) emptyList() else inside.written,
        keepsWhitespace = flags.keepsWhitespace,
        closes = flags.closes,
      )
      Located(call, at, inside.end)
    }
  }

  private fun nameAt(at: Int): String? = when {
    text.startsWith(COMMENT_NAME, at) -> COMMENT_NAME
    else -> macroName.matchAt(text, at)?.value?.takeIf { endsName(at + it.length) }
  }

  private fun endsName(at: Int): Boolean = at < text.length && text[at].let { it.isWhitespace() || it in ":|}" }

  private fun insideFrom(start: Int, depth: Int, form: ArgumentForm): Inside? {
    val arguments = mutableListOf<Run>()
    var next = argumentFrom(start, depth, form)
    while (next != null && text.startsWith(ARGUMENT_SEPARATOR, next.end)) {
      arguments += next
      next = argumentFrom(next.end + ARGUMENT_SEPARATOR.length, depth, form)
    }
    val last = next?.takeIf { text.startsWith(CLOSE, it.end) } ?: return null
    arguments += last
    return Inside(
      arguments.map { blocks.paired(it.pieces) },
      arguments.map { text.substring(it.start, it.end) },
      last.end + CLOSE.length,
    )
  }

  private fun argumentFrom(start: Int, depth: Int, form: ArgumentForm): Run? =
    run(start, depth + 1, insideCall = true) { end ->
      text.startsWith(CLOSE, end) || form == ArgumentForm.Separated && text.startsWith(ARGUMENT_SEPARATOR, end)
    }
}

private class BlockPairing(private val text: String, private val opensBlock: (MacroPiece.Call) -> Boolean) {
  fun paired(located: List<Located>): List<MacroPiece> = located.withBlocks()

  private fun List<Located>.withBlocks(): List<MacroPiece> {
    val pieces = mutableListOf<MacroPiece>()
    var index = 0
    while (index < size) {
      val opener = this[index]
      val call = (opener.piece as? MacroPiece.Call)?.takeIf(opensBlock)
      val closingIndex = call?.let { closingIndexFor(index, it.name) }
      if (call == null || closingIndex == null) {
        pieces += opener.piece
        index++
      } else {
        val closing = this[closingIndex]
        pieces += MacroPiece.Block(
          opener = call,
          content = text.substring(opener.end, closing.start),
          closing = text.substring(closing.start, closing.end),
        )
        index = closingIndex + 1
      }
    }
    return pieces
  }

  private fun List<Located>.closingIndexFor(openerIndex: Int, name: String): Int? {
    var depth = 0
    for (index in openerIndex + 1 until size) {
      val call = (this[index].piece as? MacroPiece.Call)?.takeIf { it.name.equals(name, ignoreCase = true) } ?: continue
      when {
        call.closes && depth == 0 -> return index
        call.closes -> depth--
        opensBlock(call) -> depth++
      }
    }
    return null
  }
}

private fun String.opensMacroAt(at: Int): Boolean = startsWith(OPEN, at) && !startsWith("$OPEN{", at)

private fun String.whitespaceEnd(from: Int): Int {
  var at = from
  while (at < length && this[at].isWhitespace()) at++
  return at
}

private fun MacroPiece.isBlankText(): Boolean = this is MacroPiece.Text && text.isBlank()
