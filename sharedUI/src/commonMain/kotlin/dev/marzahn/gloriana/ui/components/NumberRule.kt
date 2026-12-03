package dev.marzahn.gloriana.ui.components

internal sealed interface ReadNumber<out V> {
  data class Value<V>(val value: V) : ReadNumber<V>

  data object Bad : ReadNumber<Nothing>
}

private fun readWholeNumber(text: String): ReadNumber<Int> =
  text.trim()
    .takeIf { it.isNotEmpty() && it.all { char -> char in '0'..'9' } }
    ?.toIntOrNull()
    ?.let { ReadNumber.Value(it) }
    ?: ReadNumber.Bad

internal sealed class NumberRule<V>(private val shownEmpty: V?) {
  abstract fun read(text: String): ReadNumber<V>

  fun valueOf(text: String): V? = (read(text) as? ReadNumber.Value)?.value

  fun show(value: V): String = if (value == shownEmpty) "" else value.toString()

  data object Required : NumberRule<Int>(null) {
    override fun read(text: String): ReadNumber<Int> = readWholeNumber(text)
  }

  data object Optional : NumberRule<Int?>(null) {
    override fun read(text: String): ReadNumber<Int?> =
      if (text.isBlank()) ReadNumber.Value(null) else readWholeNumber(text)
  }

  data object OffWhenEmpty : NumberRule<Int>(0) {
    override fun read(text: String): ReadNumber<Int> =
      if (text.isBlank()) ReadNumber.Value(0) else readWholeNumber(text)
  }
}

internal enum class UnsavedEdits { Held, Dropped }
