package dev.marzahn.gloriana.logic.variables

import dev.marzahn.gloriana.logic.json.parsedElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MAX_ARRAY_INDEX = 4_294_967_294L
private const val HEX_DIGITS = 4
private const val HEX_RADIX = 16

private val strictNumber = Regex("""-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?""")
private val strictLiterals = setOf("true", "false", "null")
private val stringLiteral = Regex(""""(?:[^"\\]|\\.)*"""")
private val arrayIndex = Regex("""0|[1-9]\d*""")

internal fun javaScriptArrayOrNull(text: String): JsonArray? =
  (parsedElement(text) as? JsonArray)?.takeIf { it.isStrict() && text.stringsHoldNoControlCharacters() }

private fun JsonElement.isStrict(): Boolean = when (this) {
  is JsonArray -> all { it.isStrict() }
  is JsonObject -> values.all { it.isStrict() }
  is JsonPrimitive -> isString || content in strictLiterals || strictNumber.matches(content)
}

private fun String.stringsHoldNoControlCharacters(): Boolean =
  stringLiteral.findAll(this).none { literal -> literal.value.any { it < ' ' } }

internal fun JsonElement.stringifiedAsJavaScript(): String = when (this) {
  is JsonNull -> "null"
  is JsonPrimitive -> when {
    isString -> content.quoted()
    content in strictLiterals -> content
    else -> javaScriptNumber(content).let { if (it.isFinite()) it.writtenAsJavaScript() else "null" }
  }
  is JsonArray -> joinToString(",", "[", "]") { it.stringifiedAsJavaScript() }
  is JsonObject -> entries
    .sortedBy { it.key.arrayIndexOrNull() ?: Long.MAX_VALUE }
    .joinToString(",", "{", "}") { (name, value) -> name.quoted() + ":" + value.stringifiedAsJavaScript() }
}

private fun String.arrayIndexOrNull(): Long? =
  takeIf(arrayIndex::matches)?.toLongOrNull()?.takeIf { it <= MAX_ARRAY_INDEX }

private fun String.quoted(): String = buildString {
  append('"')
  this@quoted.forEachIndexed { index, char ->
    when {
      char == '"' -> append("\\\"")
      char == '\\' -> append("\\\\")
      char == '\b' -> append("\\b")
      char == '\u000C' -> append("\\f")
      char == '\n' -> append("\\n")
      char == '\r' -> append("\\r")
      char == '\t' -> append("\\t")
      char < ' ' || this@quoted.isLoneSurrogateAt(index) ->
        append("\\u").append(char.code.toString(HEX_RADIX).padStart(HEX_DIGITS, '0'))
      else -> append(char)
    }
  }
  append('"')
}

private fun String.isLoneSurrogateAt(index: Int): Boolean {
  val char = this[index]
  return when {
    char.isHighSurrogate() -> getOrNull(index + 1)?.isLowSurrogate() != true
    char.isLowSurrogate() -> getOrNull(index - 1)?.isHighSurrogate() != true
    else -> false
  }
}
