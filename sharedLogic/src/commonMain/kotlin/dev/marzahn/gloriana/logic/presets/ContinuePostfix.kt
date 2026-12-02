package dev.marzahn.gloriana.logic.presets

enum class ContinuePostfix(internal val text: String) {
  Empty(""),
  Space(" "),
  Newline("\n"),
  TwoNewlines("\n\n"),
  ;

  internal fun prefilled(message: String): String = message + joint(message)

  internal fun leading(message: String, added: String): String =
    if (added.firstOrNull()?.isWhitespace() != false) added else joint(message) + added

  private fun joint(message: String): String = if (message.lastOrNull()?.isWhitespace() == true) "" else text

  internal companion object {
    val Default = Space

    fun of(text: String?): ContinuePostfix = entries.firstOrNull { it.text == text } ?: Default
  }
}
