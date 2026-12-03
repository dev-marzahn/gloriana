package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.files.ExportProblem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

private const val DEFAULT_ORDER = 100
private const val DEFAULT_PROBABILITY = 100
private const val DEFAULT_DEPTH = 4
private const val DEFAULT_GROUP_WEIGHT = 100

data class Lorebook(
  val id: Uuid,
  val name: String,
  val global: Boolean,
  val entries: List<LorebookEntry>,
  val extra: JsonObject = JsonObject(emptyMap()),
)

data class LorebookItem(val id: Uuid, val name: String, val global: Boolean, val entryCount: Int)

data class LorebookEntry(val id: Uuid, val fields: LorebookEntryFields)

@Serializable
data class LorebookEntryFields(
  val keys: List<String> = emptyList(),
  val secondaryKeys: List<String> = emptyList(),
  val comment: String = "",
  val content: String = "",
  val constant: Boolean = false,
  val vectorized: Boolean = false,
  val selective: Boolean = true,
  val keyLogic: KeyLogic = KeyLogic.AndAny,
  val addMemo: Boolean = false,
  val order: Int = DEFAULT_ORDER,
  val position: EntryPosition = EntryPosition.BeforeCharacter,
  val disabled: Boolean = false,
  val ignoreBudget: Boolean = false,
  val excludeRecursion: Boolean = false,
  val preventRecursion: Boolean = false,
  val delayUntilRecursion: Int = 0,
  val alsoScans: Set<ScanSource> = emptySet(),
  val probability: Int = DEFAULT_PROBABILITY,
  val useProbability: Boolean = true,
  val depth: Int = DEFAULT_DEPTH,
  val role: DepthRole = DepthRole.System,
  val outletName: String = "",
  val group: String = "",
  val groupOverride: Boolean = false,
  val groupWeight: Int = DEFAULT_GROUP_WEIGHT,
  val useGroupScoring: Boolean? = null,
  val scanDepth: Int? = null,
  val caseSensitive: Boolean? = null,
  val matchWholeWords: Boolean? = null,
  val automationId: String = "",
  val sticky: Int? = null,
  val cooldown: Int? = null,
  val delay: Int? = null,
  val characterFilter: CharacterFilter = CharacterFilter(),
  val triggers: List<String> = emptyList(),
  val extra: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class CharacterFilter(
  val characterIds: List<Uuid> = emptyList(),
  val tags: List<String> = emptyList(),
  val exclude: Boolean = false,
) {
  fun admits(chatCharacters: Set<Uuid>): Boolean =
    characterIds.isEmpty() || characterIds.any { it in chatCharacters } != exclude

  fun without(characterId: Uuid): CharacterFilter = copy(characterIds = characterIds - characterId)
}

@Serializable
enum class KeyLogic {
  @SerialName("andAny") AndAny,
  @SerialName("notAll") NotAll,
  @SerialName("notAny") NotAny,
  @SerialName("andAll") AndAll,
}

@Serializable
enum class EntryPosition {
  @SerialName("beforeCharacter") BeforeCharacter,
  @SerialName("afterCharacter") AfterCharacter,
  @SerialName("authorsNoteTop") AuthorsNoteTop,
  @SerialName("authorsNoteBottom") AuthorsNoteBottom,
  @SerialName("atDepth") AtDepth,
  @SerialName("examplesTop") ExamplesTop,
  @SerialName("examplesBottom") ExamplesBottom,
  @SerialName("outlet") Outlet,
}

@Serializable
enum class DepthRole {
  @SerialName("system") System,
  @SerialName("user") User,
  @SerialName("assistant") Assistant,
}

@Serializable
enum class ScanSource {
  @SerialName("personaDescription") PersonaDescription,
  @SerialName("characterDescription") CharacterDescription,
  @SerialName("characterPersonality") CharacterPersonality,
  @SerialName("characterDepthPrompt") CharacterDepthPrompt,
  @SerialName("scenario") Scenario,
  @SerialName("creatorNotes") CreatorNotes,
}

sealed interface AttachTarget {
  val id: Uuid

  data class Character(override val id: Uuid) : AttachTarget

  data class Chat(override val id: Uuid) : AttachTarget

  data class Persona(override val id: Uuid) : AttachTarget
}

enum class TimedEffect { Sticky, Cooldown }

data class LorebookTimedState(
  val entryId: Uuid,
  val effect: TimedEffect,
  val start: Int,
  val end: Int,
  val protected: Boolean,
)

sealed interface LorebookSaveResult {
  data class Saved(val id: Uuid) : LorebookSaveResult

  data object Gone : LorebookSaveResult

  data class EntriesOfAnotherLorebook(val entryIds: Set<Uuid>) : LorebookSaveResult

  data object StorageFull : LorebookSaveResult

  data object Failed : LorebookSaveResult
}

enum class LorebookDeleteResult { Deleted, Gone, Failed }

sealed interface LorebookExportResult {
  data object Exported : LorebookExportResult

  data object Gone : LorebookExportResult

  data object Unreadable : LorebookExportResult

  data class Failed(val problem: ExportProblem) : LorebookExportResult
}

enum class AttachResult { Attached, Gone, Failed }

enum class DetachResult { Detached, Failed }

enum class TimedStateReplaceResult { Replaced, ChatGone, Failed }
