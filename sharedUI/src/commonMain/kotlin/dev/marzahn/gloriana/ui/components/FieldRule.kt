package dev.marzahn.gloriana.ui.components

internal sealed interface ReadField<out V> {
  data class Value<V>(val value: V) : ReadField<V>

  data object Bad : ReadField<Nothing>
}

private fun readWholeNumber(text: String): ReadField<Int> =
  text.trim()
    .takeIf { it.isNotEmpty() && it.all { char -> char in '0'..'9' } }
    ?.toIntOrNull()
    ?.let { ReadField.Value(it) }
    ?: ReadField.Bad

internal sealed class FieldRule<V>(private val shownEmpty: V?) {
  abstract fun read(text: String): ReadField<V>

  fun valueOf(text: String): V? = (read(text) as? ReadField.Value)?.value

  fun show(value: V): String = if (value == shownEmpty) "" else value.toString()

  data object RequiredNumber : FieldRule<Int>(null) {
    override fun read(text: String): ReadField<Int> = readWholeNumber(text)
  }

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
