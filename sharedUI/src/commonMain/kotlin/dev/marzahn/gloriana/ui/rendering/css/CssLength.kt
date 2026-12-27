package dev.marzahn.gloriana.ui.rendering.css

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val PERCENT = 100.0
private const val MAX_NESTING = 32
private const val CLAMP_ARGUMENTS = 3
private const val BROWSER_MAX_PIXELS = 33_554_432.0

private const val SPACE = """[ \t\r\n\f]"""
private const val NUMBER = """[+-]?(?:[0-9]+(?:\.[0-9]+)?|\.[0-9]+)(?:e[+-]?[0-9]+)?"""
private val Literal = Regex("""($NUMBER)([a-z%]*)""")
private val FunctionStart = Regex("""(calc|min|max|clamp|)\($SPACE*""")
private val FunctionEnd = Regex("""$SPACE*\)""")
private val ArgumentSeparator = Regex("""$SPACE*(,)$SPACE*""")
private val SumOperator = Regex("""$SPACE+([+-])$SPACE+""")
private val ProductOperator = Regex("""$SPACE*([*/])$SPACE*""")

internal data class CssLengthBasis(
  val fontSize: Dp,
  val rootFontSize: Dp,
  val percentOf: Dp,
  val messageWidth: Dp,
  val screenHeight: Dp,
)

internal sealed interface CssLength {
  fun toDp(basis: CssLengthBasis): Dp {
    val pixels = pixels(basis)
    return if (pixels.isNaN()) 0.dp else pixels.coerceIn(-BROWSER_MAX_PIXELS, BROWSER_MAX_PIXELS).dp
  }

  companion object {
    fun parse(value: String): CssLength? {
      val text = value.trim().lowercase()
      return when (val quantity = CssLengthParser(text).parse()) {
        is Quantity.Length -> quantity.length
        is Quantity.Number -> Measure(0.0, CssUnit.Px).takeIf { quantity.value == 0.0 && Literal.matches(text) }
        null -> null
      }
    }
  }
}

private enum class CssUnit(val symbol: String) {
  Px("px"),
  Em("em"),
  Rem("rem"),
  Percent("%"),
  Vh("vh"),
  Vw("vw"),
}

private data class Measure(val amount: Double, val unit: CssUnit) : CssLength

private data class Scaled(val length: CssLength, val factor: Double) : CssLength

private data class Sum(val terms: List<CssLength>) : CssLength

private data class Largest(val options: List<CssLength>) : CssLength

private fun CssLength.pixels(basis: CssLengthBasis): Double = when (this) {
  is Measure -> amount * unit.pixels(basis)
  is Scaled -> length.pixels(basis) * factor
  is Sum -> terms.sumOf { it.pixels(basis) }
  is Largest -> options.maxOf { it.pixels(basis) }
}

private fun CssUnit.pixels(basis: CssLengthBasis): Double = when (this) {
  CssUnit.Px -> 1.0
  CssUnit.Em -> basis.fontSize.value.toDouble()
  CssUnit.Rem -> basis.rootFontSize.value.toDouble()
  CssUnit.Percent -> basis.percentOf.value / PERCENT
  CssUnit.Vh -> basis.screenHeight.value / PERCENT
  CssUnit.Vw -> basis.messageWidth.value / PERCENT
}

private sealed interface Quantity {
  data class Number(val value: Double) : Quantity

  data class Length(val length: CssLength) : Quantity
}

private operator fun Quantity.times(factor: Double): Quantity = when (this) {
  is Quantity.Number -> Quantity.Number(value * factor)
  is Quantity.Length -> Quantity.Length(
    when (length) {
      is Measure -> length.copy(amount = length.amount * factor)
      is Scaled -> length.copy(factor = length.factor * factor)
      else -> Scaled(length, factor)
    },
  )
}

private fun multiply(left: Quantity, right: Quantity): Quantity? = when {
  right is Quantity.Number -> left * right.value
  left is Quantity.Number -> right * left.value
  else -> null
}

private fun divide(left: Quantity, right: Quantity): Quantity? =
  (right as? Quantity.Number)?.takeIf { it.value != 0.0 }?.let { left * (1 / it.value) }

private fun List<Quantity>.combine(
  numbers: (List<Double>) -> Double,
  lengths: (List<CssLength>) -> CssLength,
): Quantity? {
  val allNumbers = filterIsInstance<Quantity.Number>()
  val allLengths = filterIsInstance<Quantity.Length>()
  return when (size) {
    allNumbers.size -> Quantity.Number(numbers(allNumbers.map { it.value }))
    allLengths.size -> Quantity.Length(lengths(allLengths.map { it.length }))
    else -> null
  }
}

private fun largest(options: List<Quantity>): Quantity? = options.combine({ it.max() }, ::Largest)

private fun smallest(options: List<Quantity>): Quantity? = largest(options.map { it * -1.0 })?.times(-1.0)

private fun clamp(arguments: List<Quantity>): Quantity? =
  arguments.takeIf { it.size == CLAMP_ARGUMENTS }?.let { (lowest, preferred, highest) ->
    smallest(listOf(preferred, highest))?.let { largest(listOf(lowest, it)) }
  }

private class Operand(val operator: String, val quantity: Quantity)

private class CssLengthParser(private val text: String) {
  private var index = 0

  fun parse(): Quantity? =
    if (text.startsWith('(')) null else value(depth = 0)?.takeIf { index == text.length }

  private fun value(depth: Int): Quantity? {
    val (amount, symbol) = take(Literal)?.destructured ?: return function(depth)
    return if (symbol.isEmpty()) {
      Quantity.Number(amount.toDouble())
    } else {
      CssUnit.entries.find { it.symbol == symbol }?.let { Quantity.Length(Measure(amount.toDouble(), it)) }
    }
  }

  private fun function(depth: Int): Quantity? {
    val name = if (depth < MAX_NESTING) take(FunctionStart)?.groupValues?.get(1) else null
    val arguments = name?.let { arguments(depth + 1) }?.takeIf { take(FunctionEnd) != null }
    return when (name) {
      "min" -> arguments?.let(::smallest)
      "max" -> arguments?.let(::largest)
      "clamp" -> arguments?.let(::clamp)
      else -> arguments?.singleOrNull()
    }
  }

  private fun arguments(depth: Int): List<Quantity>? =
    operands(ArgumentSeparator) { sum(depth) }?.map(Operand::quantity)

  private fun sum(depth: Int): Quantity? = operands(SumOperator) { product(depth) }
    ?.map { if (it.operator == "-") it.quantity * -1.0 else it.quantity }
    ?.combine({ it.sum() }, ::Sum)

  private fun product(depth: Int): Quantity? = operands(ProductOperator) { value(depth) }
    ?.fold(Quantity.Number(1.0) as Quantity?) { result, operand ->
      result?.let { if (operand.operator == "/") divide(it, operand.quantity) else multiply(it, operand.quantity) }
    }

  private fun operands(operator: Regex, next: () -> Quantity?): List<Operand>? {
    val operands = mutableListOf<Operand>()
    var symbol: String? = ""
    while (symbol != null) {
      val quantity = next() ?: return null
      operands += Operand(symbol, quantity)
      symbol = take(operator)?.groupValues?.get(1)
    }
    return operands
  }

  private fun take(pattern: Regex): MatchResult? =
    pattern.matchAt(text, index)?.also { index = it.range.last + 1 }
}
