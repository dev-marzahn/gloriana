package dev.marzahn.gloriana.logic.presets

import kotlin.uuid.Uuid

enum class EntryRole {
  System,
  User,
  Assistant,
}

sealed interface EntryPlacement {
  val hasNegativeDepth: Boolean

  data object Relative : EntryPlacement {
    override val hasNegativeDepth: Boolean get() = false
  }

  data class InChat(val depth: Int) : EntryPlacement {
    override val hasNegativeDepth: Boolean get() = depth < 0
  }
}

enum class FilledWith(internal val identifiers: Set<String>) {
  ChatMessages(setOf("chatHistory")),
  LorebookEntries(LoreMarker.entries.map { it.identifier }.toSet()),
  PersonaDescription(setOf("personaDescription")),
  CharacterDescription(setOf("charDescription")),
  CharacterPersonality(setOf("charPersonality")),
  Scenario(setOf("scenario")),
  ExampleMessages(setOf("dialogueExamples")),
}

enum class LoreMarker(internal val identifier: String) {
  BeforeCharacter("worldInfoBefore"),
  AfterCharacter("worldInfoAfter"),
}

enum class OverriddenByCharacter(internal val identifier: String) {
  MainPrompt("main"),
  PostHistoryInstructions("jailbreak"),
}

sealed interface PresetRow {
  val id: Uuid
}

data class PresetEntry(
  override val id: Uuid,
  val identifier: String,
  val name: String,
  val text: String,
  val filledByApp: Boolean,
  val enabled: Boolean,
  val role: EntryRole,
  val placement: EntryPlacement,
) : PresetRow {
  val isDeletable: Boolean
    get() = !filledByApp

  val filledWith: FilledWith?
    get() = FilledWith.entries.firstOrNull { identifier in it.identifiers }?.takeIf { filledByApp }

  val loreMarker: LoreMarker?
    get() = LoreMarker.entries.firstOrNull { it.identifier == identifier }?.takeIf { filledByApp }

  val overriddenByCharacter: OverriddenByCharacter?
    get() = OverriddenByCharacter.entries.firstOrNull { it.identifier == identifier }

  companion object {
    fun blank(id: Uuid): PresetEntry = PresetEntry(
      id = id,
      identifier = id.toString(),
      name = "",
      text = "",
      filledByApp = false,
      enabled = true,
      role = EntryRole.System,
      placement = EntryPlacement.Relative,
    )
  }
}

data class PresetGroup(override val id: Uuid, val name: String) : PresetRow

data class PresetContent(
  val rows: List<PresetRow>,
  val wrappers: WrapperPrompts,
  val continuePostfix: ContinuePostfix,
) {
  val entries: List<PresetEntry> get() = rows.filterIsInstance<PresetEntry>()
}

data class Preset(
  val id: Uuid,
  val name: String,
  val content: PresetContent,
  val tags: List<String> = emptyList(),
)

sealed interface StoredPreset {
  data class Readable(val preset: Preset) : StoredPreset

  data object Unreadable : StoredPreset
}

data class PresetSummary(val id: Uuid, val name: String, val entries: Int, val entriesOn: Int)
