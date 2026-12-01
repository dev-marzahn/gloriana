package dev.marzahn.gloriana.logic.connection.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val SECTION_JOIN = "\n\n"

internal fun <T> List<T>.splitAtLeadingSystem(role: (T) -> SectionRole): Pair<List<T>, List<T>> {
  val leading = takeWhile { role(it) == SectionRole.System }
  return leading to drop(leading.size)
}

internal fun <T> List<T>.openedWith(turn: T?, role: (T) -> SectionRole): List<T> {
  if (turn == null) return this
  val (leading, spoken) = splitAtLeadingSystem(role)
  return leading + turn + spoken
}

internal fun leadingSystemText(sections: List<PromptSection>): String? = sections
  .splitAtLeadingSystem { it.role }
  .first
  .takeIf { it.isNotEmpty() }
  ?.joinToString(SECTION_JOIN) { it.text }

internal fun afterLeadingSystem(sections: List<PromptSection>): List<PromptSection> =
  sections.splitAtLeadingSystem { it.role }.second

internal val SectionRole.wireName: String
  get() = when (this) {
    SectionRole.System -> "system"
    SectionRole.User -> "user"
    SectionRole.Assistant -> "assistant"
  }

internal fun roleMessages(sections: List<PromptSection>): JsonArray = buildJsonArray {
  sections.forEach { section ->
    add(
      buildJsonObject {
        put("role", section.role.wireName)
        put("content", section.text)
      },
    )
  }
}
