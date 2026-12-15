package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.logic.tags.tagKey
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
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

@ConsistentCopyVisibility
data class ChatCast internal constructor(
  val characterIds: Set<Uuid>,
  internal val tagKeys: Set<String>,
) {
  companion object {
    val Empty = ChatCast(emptySet(), emptySet())

    fun of(characterIds: Set<Uuid>, tagNames: Iterable<String>): ChatCast =
      ChatCast(characterIds, tagNames.mapNotNullTo(HashSet()) { tagKey(it).ifEmpty { null } })
  }
}

@Serializable(with = CharacterFilterSerializer::class)
data class CharacterFilter(
  val characterIds: List<Uuid> = emptyList(),
  val tags: List<String> = emptyList(),
  val exclude: Boolean = false,
  val emptied: Boolean = false,
) {
  init {
    require(!emptied || (characterIds.isEmpty() && tags.isEmpty() && !exclude)) {
      "An emptied CharacterFilter cannot have characterIds, tags, or exclude set"
    }
  }

  private val state: State
    get() = when {
      emptied -> State.Emptied
      characterIds.isEmpty() && tags.isEmpty() -> State.Empty
      else -> State.Matching(characterIds, tags, exclude)
    }

  fun admits(cast: ChatCast): Boolean = when (val current = state) {
    State.Empty -> true
    State.Emptied -> false
    is State.Matching -> current.matches(cast) != current.exclude
  }

  fun hasNothingToMatch(liveCharacterIds: Set<Uuid>?, libraryTagKeys: Set<String>?): Boolean =
    when (val current = state) {
      State.Empty -> false
      State.Emptied -> true
      is State.Matching -> !current.exclude && !current.canMatchAny(liveCharacterIds, libraryTagKeys)
    }

  fun without(characterId: Uuid): CharacterFilter {
    if (characterId !in characterIds) return this
    val remaining = characterIds - characterId
    return copy(
      characterIds = remaining,
      emptied = remaining.isEmpty() && tags.isEmpty() && !exclude,
    )
  }

  fun withCharacters(ids: List<Uuid>): CharacterFilter = copy(characterIds = ids, emptied = false)

  fun withTags(tags: List<String>): CharacterFilter = copy(tags = tags, emptied = false)

  fun withExclude(exclude: Boolean): CharacterFilter = copy(exclude = exclude, emptied = false)

  private sealed interface State {
    data object Empty : State

    data object Emptied : State

    data class Matching(
      val characterIds: List<Uuid>,
      val tags: List<String>,
      val exclude: Boolean,
    ) : State {
      fun matches(cast: ChatCast): Boolean =
        characterIds.any { it in cast.characterIds } ||
          (cast.tagKeys.isNotEmpty() && tags.any { tag -> tagKey(tag).let { it.isNotEmpty() && it in cast.tagKeys } })

      fun canMatchAny(liveCharacterIds: Set<Uuid>?, libraryTagKeys: Set<String>?): Boolean {
        val characterCanMatch = characterIds.isNotEmpty() &&
          (liveCharacterIds == null || characterIds.any { it in liveCharacterIds })
        val tagCanMatch = tags.isNotEmpty() &&
          (libraryTagKeys == null || tags.any { tag -> tagKey(tag).let { it.isNotEmpty() && it in libraryTagKeys } })
        return characterCanMatch || tagCanMatch
      }
    }
  }
}

object CharacterFilterSerializer : KSerializer<CharacterFilter> {
  @Serializable
  private data class Surrogate(
    val characterIds: List<Uuid> = emptyList(),
    val tags: List<String> = emptyList(),
    val exclude: Boolean = false,
    val emptied: Boolean = false,
  )

  private val delegate = Surrogate.serializer()

  override val descriptor: SerialDescriptor = delegate.descriptor

  override fun serialize(encoder: Encoder, value: CharacterFilter) {
    delegate.serialize(
      encoder,
      Surrogate(value.characterIds, value.tags, value.exclude, value.emptied),
    )
  }

  override fun deserialize(decoder: Decoder): CharacterFilter {
    val raw = delegate.deserialize(decoder)
    val emptied = raw.emptied && raw.characterIds.isEmpty() && raw.tags.isEmpty() && !raw.exclude
    return CharacterFilter(raw.characterIds, raw.tags, raw.exclude, emptied)
  }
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
