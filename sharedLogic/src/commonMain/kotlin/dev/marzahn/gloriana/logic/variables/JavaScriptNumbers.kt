package dev.marzahn.gloriana.logic.variables

import kotlin.math.abs

private const val MAX_PLAIN_POINT = 21
private const val MIN_PLAIN_POINT = -6

private val controlSpaceCodes = 0x09..0x0D
private val typographicSpaceCodes = 0x2000..0x200A
private val otherSpaceCodes = setOf(0x20, 0xA0, 0x1680, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000, 0xFEFF)

private val decimalLiteral = Regex("""[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?""")
private val infinityLiteral = Regex("""[+-]?Infinity""")
private val radixLiteral = Regex("""0([xXoObB])(\w+)""")
private val radixMarks = mapOf("x" to 16, "o" to 8, "b" to 2)

internal fun Char.isJavaScriptWhitespace(): Boolean =
  code in controlSpaceCodes || code in typographicSpaceCodes || code in otherSpaceCodes

internal fun String.trimmedAsJavaScript(): String = trim(Char::isJavaScriptWhitespace)

internal fun javaScriptNumber(text: String): Double {
  val literal = text.trimmedAsJavaScript()
  return when {
    literal.isEmpty() -> 0.0
    infinityLiteral.matches(literal) ->
      if (literal.startsWith('-')) Double.NEGATIVE_INFINITY else Double.POSITIVE_INFINITY
    decimalLiteral.matches(literal) -> literal.toDouble()
    else -> radixNumber(literal) ?: Double.NaN
  }
}

private fun radixNumber(literal: String): Double? {
  val (mark, digits) = radixLiteral.matchEntire(literal)?.destructured ?: return null
  val radix = radixMarks.getValue(mark.lowercase())
  return digits.takeIf { written -> written.all { it.digitToIntOrNull(radix) != null } }
    ?.fold(0.0) { value, digit -> value * radix + digit.digitToInt(radix) }
}

internal fun Double.writtenAsJavaScript(): String = when {
  isNaN() -> "NaN"
  this == Double.POSITIVE_INFINITY -> "Infinity"
  this == Double.NEGATIVE_INFINITY -> "-Infinity"
  this == 0.0 -> "0"
  this < 0 -> "-" + (-this).writtenAsJavaScript()
  else -> DecimalDigits.shortestFor(this).written()
}

private class DecimalDigits(val digits: String, val pointAt: Int) {
  private val value: Double get() = "0.${digits}e$pointAt".toDouble()

  fun rounded(length: Int): DecimalDigits {
    val kept = digits.take(length)
    if (digits[length] < '5') return DecimalDigits(kept, pointAt).withoutTrailingZeros()
    val carried = kept.trimEnd('9')
    return when {
      carried.isEmpty() -> DecimalDigits("1", pointAt + 1)
      else -> DecimalDigits(carried.dropLast(1) + (carried.last() + 1), pointAt)
    }
  }

  fun withoutTrailingZeros() = DecimalDigits(digits.trimEnd('0'), pointAt)

  fun written(): String {
    val length = digits.length
    return when {
      pointAt in length..MAX_PLAIN_POINT -> digits + "0".repeat(pointAt - length)
      pointAt in 1..MAX_PLAIN_POINT -> digits.take(pointAt) + "." + digits.drop(pointAt)
      pointAt in (MIN_PLAIN_POINT + 1)..0 -> "0." + "0".repeat(-pointAt) + digits
      else -> {
        val exponent = pointAt - 1
        val fraction = if (length > 1) "." + digits.drop(1) else ""
        digits.first() + fraction + "e" + (if (exponent >= 0) "+" else "-") + abs(exponent)
      }
    }
  }

  companion object {
    fun shortestFor(positive: Double): DecimalDigits {
      val full = platformDigits(positive)
      return (1 until full.digits.length).asSequence()
        .map(full::rounded)
        .firstOrNull { it.value == positive }
        ?: full
    }

    private fun platformDigits(positive: Double): DecimalDigits {
      val written = positive.toString().lowercase()
      val mantissa = written.substringBefore('e')
      val exponent = written.substringAfter('e', "0").toInt()
      val whole = mantissa.substringBefore('.')
      val digits = whole + mantissa.substringAfter('.', "")
      val leadingZeros = digits.takeWhile { it == '0' }.length
      return DecimalDigits(digits.drop(leadingZeros), whole.length + exponent - leadingZeros).withoutTrailingZeros()
    }
  }
}
