package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.presets.WrapperPrompts

private const val WORLD_INFO_PLACEHOLDER = "{0}"

internal class WorldInfo(val text: String, val parts: List<SectionPart>)

internal fun WrapperPrompts.worldInfoAround(entries: List<SectionPart>, marker: SectionOrigin): WorldInfo {
  val format = this[WrapperPrompt.WorldInfoFormat]
  return when {
    format.isBlank() -> WorldInfo(entries.joinedText(), entries)
    WORLD_INFO_PLACEHOLDER !in format ->
      WorldInfo(format, listOf(SectionPart(marker, format, emptyList(), placesSummary = false)))
    else -> entries.framedBy(format, marker)
  }
}

private fun List<SectionPart>.joinedText() = joinToString("\n") { it.text }

private fun List<SectionPart>.framedBy(format: String, marker: SectionOrigin): WorldInfo {
  val joined = joinedText()
  val before = format.substringBefore(WORLD_INFO_PLACEHOLDER)
  val after = format.substringAfter(WORLD_INFO_PLACEHOLDER).replace(WORLD_INFO_PLACEHOLDER, joined)
  val parts = listOfNotNull(before.formatPart(marker)) + this + listOfNotNull(after.formatPart(marker))
  return WorldInfo(before + joined + after, parts)
}

private fun String.formatPart(marker: SectionOrigin): SectionPart? =
  takeIf(String::isNotEmpty)?.let { SectionPart(marker, it, emptyList(), placesSummary = false) }
