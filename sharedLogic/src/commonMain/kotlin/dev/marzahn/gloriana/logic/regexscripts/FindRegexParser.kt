package dev.marzahn.gloriana.logic.regexscripts

internal data class ParsedFindRegex(
  val pattern: String,
  val flags: String,
)

internal object FindRegexParser {
  private val format = Regex("""(/?)(.+)\1([a-z]*)""", RegexOption.IGNORE_CASE)
  private val sillyTavernFlags = setOf('g', 'm', 'i', 'x', 'X', 's', 'u', 'U', 'A', 'J')

  fun parse(input: String): ParsedFindRegex? {
    val match = format.find(input) ?: return null
    val pattern = match.groupValues[2]
    val flags = match.groupValues[3]
    return if (flags.isNotEmpty() && !hasValidSillyTavernFlags(flags)) {
      ParsedFindRegex(pattern = input, flags = "")
    } else {
      ParsedFindRegex(pattern = pattern, flags = flags)
    }
  }

  fun sanitizeMacro(value: String): String =
    if (value.isEmpty()) {
      value
    } else {
      buildString(value.length) {
        for (ch in value) {
          when (ch) {
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\u000B' -> append("\\v")
            '\u000C' -> append("\\f")
            '\u0000' -> append("\\0")
            '.', '^', '$', '*', '+', '?', '{', '}', '[', ']', '\\', '/', '|', '(', ')' -> {
              append('\\')
              append(ch)
            }
            else -> append(ch)
          }
        }
      }
    }

  private fun hasValidSillyTavernFlags(flags: String): Boolean {
    val seen = HashSet<Char>(flags.length)
    return flags.all { it in sillyTavernFlags && seen.add(it) }
  }
}
