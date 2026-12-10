package dev.marzahn.gloriana.logic.prompt.macros

import kotlin.random.Random

private const val MAX_PASSES = 10
private const val WHOLE_TEXT = ""

internal const val MAX_WRITTEN_CHARS = 1_000_000

private val legacyTimeOffset = Regex("""\{\{time_(UTC[+-]\d+)\}\}""", RegexOption.IGNORE_CASE)
private val leadingNewlines = Regex("""^(?:\r?\n)+""")

internal sealed interface Expansion {
  data class Expanded(val text: String) : Expansion

  data class Verbatim(val text: String) : Expansion

  data class Summary(val text: String) : Expansion

  data object AsWritten : Expansion

  data object Trim : Expansion
}

internal sealed interface MacroExpansion {
  val text: String
  val placedSummary: Boolean

  data class Complete(override val text: String, override val placedSummary: Boolean) : MacroExpansion

  data class Bounded(override val text: String, override val placedSummary: Boolean) : MacroExpansion
}

fun String.expandMacros(context: MacroContext): String = macroExpansion(context).text

fun String.expandMacros(context: MacroContext, transformExpanded: (String) -> String): String =
  Expander(v1Macros, context, this, transformExpanded).expansion().text

internal fun String.macroExpansion(context: MacroContext): MacroExpansion =
  Expander(v1Macros, context, this).expansion()

private sealed interface Segment {
  class Text(val text: String, val site: String) : Segment

  class Verbatim(val text: String) : Segment

  class Summary(val text: String) : Segment

  data object Trim : Segment
}

private sealed interface Pass {
  class Changed(val segments: List<Segment>) : Pass

  data object Unchanged : Pass

  data object Exceeded : Pass
}

private class EvaluatedArgument(val raw: String, val value: String)

private class Evaluated(
  val call: MacroPiece.Call,
  val block: MacroPiece.Block?,
  val site: String,
  val arguments: List<EvaluatedArgument>,
  val expansion: Expansion,
) {
  val asWritten: String
    get() = "{{${call.opening}${arguments.joinToString(call.form.separator) { it.raw }}}}" +
      block?.let { it.content + it.closing }.orEmpty()

  val text: String get() = expansion.writtenText ?: asWritten

  fun segment(transform: ((String) -> String)? = null): Segment = when (expansion) {
    is Expansion.Expanded ->
      if (transform != null) Segment.Verbatim(transform(expansion.text)) else Segment.Text(expansion.text, site)
    is Expansion.Verbatim -> Segment.Verbatim(transform?.invoke(expansion.text) ?: expansion.text)
    is Expansion.Summary -> Segment.Summary(transform?.invoke(expansion.text) ?: expansion.text)
    Expansion.AsWritten -> Segment.Text(asWritten, site)
    Expansion.Trim -> Segment.Trim
  }
}

private class Expander(
  private val table: MacroTable,
  private val context: MacroContext,
  private val original: String,
  private val transformExpanded: ((String) -> String)? = null,
) {
  private var writable = MAX_WRITTEN_CHARS

  fun expansion(): MacroExpansion = expanded(listOf(Segment.Text(original, WHOLE_TEXT)), MAX_PASSES)

  private fun expanded(segments: List<Segment>, passesLeft: Int): MacroExpansion {
    val variablesBefore = context.variables.checkpoint()
    val pass = if (passesLeft == 0) Pass.Unchanged else pass(segments)
    return when (pass) {
      Pass.Unchanged -> MacroExpansion.Complete(segments.joined(), segments.placesSummary())
      Pass.Exceeded -> {
        context.variables.restore(variablesBefore)
        MacroExpansion.Bounded(segments.joined(), segments.placesSummary())
      }
      is Pass.Changed -> expanded(pass.segments, passesLeft - 1)
    }
  }

  private fun pass(segments: List<Segment>): Pass {
    val next = segments.mapAll { segment ->
      when (segment) {
        Segment.Trim, is Segment.Verbatim, is Segment.Summary -> listOf(segment)
        is Segment.Text -> expandedText(segment)
      }
    }?.flatten()
    return when {
      next == null -> Pass.Exceeded
      next.writesTheSameAs(segments) -> Pass.Unchanged
      else -> Pass.Changed(next)
    }
  }

  private fun expandedText(segment: Segment.Text): List<Segment>? =
    macroPieces(segment.text.replace(legacyTimeOffset, "{{time::$1}}"), table::opensBlock)
      .withIndex().toList().mapAll { (index, piece) ->
        when (piece) {
          is MacroPiece.Text -> Segment.Text(piece.text, segment.site)
          is MacroPiece.Call -> evaluated(piece, null, "${segment.site}/$index")?.segment(transformExpanded)
          is MacroPiece.Block -> evaluated(piece.opener, piece, "${segment.site}/$index")?.segment(transformExpanded)
        }
      }

  private fun resolved(text: String, site: String): String =
    expandedText(Segment.Text(text, site))?.joined().orEmpty()

  private fun evaluated(call: MacroPiece.Call, block: MacroPiece.Block?, site: String): Evaluated? {
    val macro = table[call.name]?.takeIf { it.accepts(call) }
    val arguments = when (macro?.body) {
      is MacroBody.Block -> call.writtenArguments.map { EvaluatedArgument(raw = it, value = it.trim()) }
      else -> call.arguments.withIndex().toList().mapAll { (index, pieces) -> argument(pieces, "$site.$index") }
    } ?: return null
    val values = arguments.map { it.value } + listOfNotNull(block?.content)
    val expansion = macro?.takeIf { values.size in it.arity }
      ?.let { expansionOf(it.body, values, call, site) }
      ?: Expansion.AsWritten
    writable -= expansion.writtenText?.length ?: 0
    return Evaluated(call, block, site, arguments, expansion).takeIf { writable >= 0 }
  }

  private fun expansionOf(body: MacroBody, values: List<String>, call: MacroPiece.Call, site: String): Expansion =
    when (body) {
      is MacroBody.Inline -> body.expand(MacroCall(values, context) { pickRandom(site) })
      is MacroBody.Block -> {
        var resolutions = 0
        body.expand(
          BlockCall(values, call.keepsWhitespace, context, table) { text ->
            resolved(text, "$site>${resolutions++}")
          },
        )
      }
    }

  private fun argument(pieces: List<MacroPiece>, site: String): EvaluatedArgument? {
    val texts = pieces.withIndex().toList().mapAll { (index, piece) ->
      when (piece) {
        is MacroPiece.Text -> piece.text
        is MacroPiece.Call -> evaluated(piece, null, "$site:$index")?.text
        is MacroPiece.Block -> evaluated(piece.opener, piece, "$site:$index")?.text
      }
    } ?: return null
    val value = texts.mapIndexed { index, text ->
      if (pieces[index] is MacroPiece.Text) text.trimmedAtEdges(index == 0, index == texts.lastIndex) else text
    }
    return EvaluatedArgument(raw = texts.joinToString(""), value = value.joinToString(""))
  }

  private fun pickRandom(site: String): Random =
    Random("${context.pickSeed}-${original.hashCode()}-$site".hashCode())
}

private inline fun <T, R : Any> List<T>.mapAll(transform: (T) -> R?): List<R>? {
  val mapped = ArrayList<R>(size)
  for (item in this) mapped += transform(item) ?: return null
  return mapped
}

private fun String.trimmedAtEdges(first: Boolean, last: Boolean): String = when {
  first && last -> trim()
  first -> trimStart()
  last -> trimEnd()
  else -> this
}

private val Expansion.writtenText: String?
  get() = when (this) {
    is Expansion.Expanded -> text
    is Expansion.Verbatim -> text
    is Expansion.Summary -> text
    Expansion.AsWritten, Expansion.Trim -> null
  }

private val Segment.writtenText: String?
  get() = when (this) {
    is Segment.Text -> text
    is Segment.Verbatim -> text
    is Segment.Summary -> text
    Segment.Trim -> null
  }

private fun List<Segment>.placesSummary(): Boolean = any { it is Segment.Summary }

private fun List<Segment>.writesTheSameAs(other: List<Segment>): Boolean =
  writtenRuns() == other.writtenRuns() && placesSummary() == other.placesSummary()

private fun List<Segment>.writtenRuns(): List<String> {
  val runs = mutableListOf(StringBuilder())
  forEach { segment ->
    segment.writtenText?.let { runs.last().append(it) } ?: runs.add(StringBuilder())
  }
  return runs.map(StringBuilder::toString)
}

private fun List<Segment>.joined(): String = buildString {
  var afterTrim = false
  this@joined.forEach { segment ->
    val text = segment.writtenText
    if (text == null) {
      dropTrailingNewlines()
      afterTrim = true
    } else {
      append(if (afterTrim) text.replace(leadingNewlines, "") else text)
      afterTrim = afterTrim && text.isEmpty()
    }
  }
}

private fun StringBuilder.dropTrailingNewlines() {
  while (endsWith("\n")) setLength(length - if (endsWith("\r\n")) 2 else 1)
}
