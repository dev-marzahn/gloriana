package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.connection.api.PromptSection
import dev.marzahn.gloriana.logic.connection.api.SectionRole

internal fun place(gathering: Gathering): List<AssembledSection> = gathering.inOrder.flatMap { gathered ->
  when (gathered) {
    is Gathered.Fixed -> listOf(gathered.section)
    is Gathered.History ->
      listOfNotNull(gathered.opening) + withInChat(gathered.messages, gathering.inChat) +
        listOfNotNull(gathered.closing)
  }
}

private class Injected(val depth: Int, val section: AssembledSection)

private val deepestFirstThenByRole = compareByDescending<Injected> { it.depth }.thenBy { it.section.roleRank }

private fun withInChat(messages: List<AssembledSection>, inChat: List<InChatSection>): List<AssembledSection> {
  val atPoint = mergedPerDepthAndRole(inChat)
    .sortedWith(deepestFirstThenByRole)
    .groupBy { (messages.size - it.depth).coerceIn(0, messages.size) }
  return (0..messages.size).flatMap { point ->
    atPoint[point].orEmpty().map { it.section } + listOfNotNull(messages.getOrNull(point))
  }
}

private fun mergedPerDepthAndRole(inChat: List<InChatSection>): List<Injected> =
  inChat.groupBy { it.depth to it.section.section.role }.mapNotNull { (place, sections) ->
    merged(place.second, sections)?.let { Injected(place.first, it) }
  }

private fun merged(role: SectionRole, sections: List<InChatSection>): AssembledSection? {
  val inOrder = sections.sortedBy { it.injection.rankAtItsDepth }
  val (presetEntries, extensionPrompts) = inOrder.partition { it.injection == Injection.PresetEntry }
  val presetText = presetEntries.joinToString("\n") { it.section.section.text }
  val extensionText = extensionPrompts.joinToString("\n") { it.section.section.text.trim() }
  val text = listOf(presetText, extensionText).filter(String::isNotEmpty).joinToString("\n", transform = String::trim)
  val parts = inOrder.flatMap { it.section.partsInIt }
  return text.takeIf(String::isNotEmpty)?.let { AssembledSection.of(PromptSection(role, it), parts) }
}

private val AssembledSection.roleRank: Int
  get() = when (section.role) {
    SectionRole.Assistant -> 0
    SectionRole.User -> 1
    SectionRole.System -> 2
  }
