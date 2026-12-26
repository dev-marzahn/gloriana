package dev.marzahn.gloriana.ui.components

internal sealed interface ReadField<out V> {
  data class Value<V>(val value: V) : ReadField<V>

  data object Bad : ReadField<Nothing>
}

private val WholeNumbers = 0..Int.MAX_VALUE

private val WholeNumberText = Regex("-?[0-9]+")

private fun wholeNumberIn(text: String): Double? = text.trim().takeIf(WholeNumberText::matches)?.toDouble()

private fun readWholeNumber(text: String, range: IntRange = WholeNumbers): ReadField<Int> =
  wholeNumberIn(text)
    ?.takeIf { it >= range.first && it <= range.last }
    ?.let { ReadField.Value(it.toInt()) }
    ?: ReadField.Bad

internal sealed class FieldRule<V>(private val shownEmpty: V?) {
  abstract fun read(text: String): ReadField<V>

  fun valueOf(text: String): V? = (read(text) as? ReadField.Value)?.value

  fun show(value: V): String = if (value == shownEmpty) "" else value.toString()

  open class NumberWithin(private val range: IntRange) : FieldRule<Int>(null) {
    override fun read(text: String): ReadField<Int> = readWholeNumber(text, range)

    fun numberIn(text: String): Double? = wholeNumberIn(text)
  }

  data object RequiredNumber : NumberWithin(WholeNumbers)

  data object OptionalNumber : FieldRule<Int?>(null) {
    override fun read(text: String): ReadField<Int?> =
      if (text.isBlank()) ReadField.Value(null) else readWholeNumber(text)
  }

  data object OffWhenEmpty : FieldRule<Int>(0) {
    override fun read(text: String): ReadField<Int> =
      if (text.isBlank()) ReadField.Value(0) else readWholeNumber(text)
  }

  data object RequiredName : FieldRule<String>(null) {
    override fun read(text: String): ReadField<String> =
      text.trim().takeIf(String::isNotEmpty)?.let { ReadField.Value(it) } ?: ReadField.Bad
  }
}

internal enum class UnsavedEdits { Held, Dropped }
