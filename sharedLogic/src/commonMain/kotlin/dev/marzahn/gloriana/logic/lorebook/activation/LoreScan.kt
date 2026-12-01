package dev.marzahn.gloriana.logic.lorebook.activation

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.lorebook.ScanSource
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt

private const val DEFAULT_SCAN_DEPTH = 2
private const val MAX_SCAN_DEPTH = 1000
private const val MATCHER = "\u0001"
private const val JOINER = "\n" + MATCHER

class LoreScan(newestFirst: List<String>, private val sources: Map<ScanSource, Lazy<String>>) {
  private val messages = newestFirst.take(MAX_SCAN_DEPTH).map(String::trim)

  internal fun text(scanDepth: Int?, alsoScans: Set<ScanSource>): String {
    val depth = (scanDepth ?: DEFAULT_SCAN_DEPTH).coerceAtMost(MAX_SCAN_DEPTH)
    if (depth <= 0) return ""
    val scanned = ScanSource.entries
      .filter { it in alsoScans }
      .mapNotNull { sources[it]?.value }
      .filter(String::isNotEmpty)
    return MATCHER + messages.take(depth).joinToString(JOINER) + scanned.joinToString("") { JOINER + it }
  }

  companion object {
    fun of(
      messages: List<ChatMessage>,
      character: CharacterFields,
      persona: PersonaInPrompt,
      expand: (String) -> String,
    ): LoreScan = LoreScan(
      messages.filterNot { it.hidden }.asReversed().map { "${it.speaker(character, persona)}: ${it.shown.text}" },
      mapOf(
        ScanSource.PersonaDescription to persona.description,
        ScanSource.CharacterDescription to character.description,
        ScanSource.CharacterPersonality to character.personality,
        ScanSource.CharacterDepthPrompt to character.characterNote?.text.orEmpty(),
        ScanSource.Scenario to character.scenario,
        ScanSource.CreatorNotes to character.creatorNotes,
      ).mapValues { (_, text) -> lazy { expand(text.trim()) } },
    )
  }
}

private fun ChatMessage.speaker(character: CharacterFields, persona: PersonaInPrompt): String = when (role) {
  MessageRole.User -> persona.name
  MessageRole.Character -> character.name
}
