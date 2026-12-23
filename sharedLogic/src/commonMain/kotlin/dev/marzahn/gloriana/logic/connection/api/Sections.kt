package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.roles.PromptRole
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val SECTION_JOIN = "\n\n"

internal fun <T> List<T>.splitAtLeadingSystem(role: (T) -> PromptRole): Pair<List<T>, List<T>> {
  val leading = takeWhile { role(it) == PromptRole.System }
  return leading to drop(leading.size)
}

internal fun leadingSystemText(sections: List<PromptSection>): String? = sections
  .splitAtLeadingSystem { it.role }
  .first
  .takeIf { it.isNotEmpty() }
  ?.joinToString(SECTION_JOIN) { it.text }

internal fun afterLeadingSystem(sections: List<PromptSection>): List<PromptSection> =
  sections.splitAtLeadingSystem { it.role }.second

internal fun roleMessages(
  sections: List<PromptSection>,
  name: (PromptSection) -> String? = { null },
): JsonArray = buildJsonArray {
  sections.forEach { section ->
    add(
      buildJsonObject {
        put("role", section.role.key)
        put("content", section.text)
        name(section)?.let { put("name", it) }
      },
    )
  }
}
