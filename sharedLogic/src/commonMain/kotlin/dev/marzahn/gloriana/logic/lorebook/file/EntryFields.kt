package dev.marzahn.gloriana.logic.lorebook.file

import dev.marzahn.gloriana.logic.json.asBoolean
import dev.marzahn.gloriana.logic.json.asLiteral
import dev.marzahn.gloriana.logic.json.asString
import dev.marzahn.gloriana.logic.lorebook.CharacterFilter
import dev.marzahn.gloriana.logic.lorebook.DepthRole
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.KeyLogic
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.ScanSource
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

internal sealed interface CardKey {
  val name: String

  data class Top(override val name: String) : CardKey

  data class InExtensions(override val name: String) : CardKey
}

internal class Codec<T>(val encode: (T) -> JsonElement, val decode: (JsonElement) -> T?)

internal class EntryField<T>(
  val worldInfoKey: String,
  val cardKey: CardKey,
  private val codec: Codec<T>,
  private val cardCodec: Codec<T> = codec,
  private val get: (LorebookEntryFields) -> T,
  private val set: LorebookEntryFields.(T) -> LorebookEntryFields,
) {
  fun worldInfoValue(fields: LorebookEntryFields): JsonElement = codec.encode(get(fields))

  fun cardValue(fields: LorebookEntryFields): JsonElement = cardCodec.encode(get(fields))

  fun readWorldInfo(fields: LorebookEntryFields, value: JsonElement?) = read(fields, value, codec)

  fun readCard(fields: LorebookEntryFields, value: JsonElement?) = read(fields, value, cardCodec)

  private fun read(fields: LorebookEntryFields, value: JsonElement?, codec: Codec<T>): LorebookEntryFields =
    value?.let(codec.decode)?.let { fields.set(it) } ?: fields
}

private val Text = Codec<String>(::JsonPrimitive) { it.asString() }

private val Texts = Codec<List<String>>({ texts -> JsonArray(texts.map(::JsonPrimitive)) }) { element ->
  (element as? JsonArray)?.mapNotNull { it.asString() }
}

private val Flag = Codec<Boolean>(::JsonPrimitive) { it.asBoolean() }

private val InvertedFlag = Codec<Boolean>({ JsonPrimitive(!it) }) { element -> element.asBoolean()?.not() }

private val Number = Codec<Int>(::JsonPrimitive) { it.asLiteral()?.intOrNull }

private val NumberOrFlag = Codec<Int>(::JsonPrimitive) { element ->
  element.asLiteral()?.let { literal -> literal.intOrNull ?: literal.booleanOrNull?.let { if (it) 1 else 0 } }
}

private val OptionalNumber = Codec<Int?>({ it?.let(::JsonPrimitive) ?: JsonNull }) { it.asLiteral()?.intOrNull }

private val OptionalFlag = Codec<Boolean?>({ it?.let(::JsonPrimitive) ?: JsonNull }) { it.asBoolean() }

private fun <E : Enum<E>> indexOf(values: List<E>) =
  Codec<E>({ JsonPrimitive(it.ordinal) }) { element -> element.asLiteral()?.intOrNull?.let(values::getOrNull) }

private val Filter = Codec<CharacterFilter>({ filter ->
  JsonObject(
    mapOf(
      FILTER_EXCLUDE_KEY to JsonPrimitive(filter.exclude),
      FILTER_NAMES_KEY to Texts.encode(filter.names),
      FILTER_TAGS_KEY to Texts.encode(filter.tags),
    ),
  )
}) { element ->
  (element as? JsonObject)?.let { filter ->
    CharacterFilter(
      names = filter[FILTER_NAMES_KEY]?.let(Texts.decode).orEmpty(),
      tags = filter[FILTER_TAGS_KEY]?.let(Texts.decode).orEmpty(),
      exclude = filter[FILTER_EXCLUDE_KEY].asBoolean() ?: false,
    )
  }
}

private const val FILTER_EXCLUDE_KEY = "isExclude"
private const val FILTER_NAMES_KEY = "names"
private const val FILTER_TAGS_KEY = "tags"

private fun scans(source: ScanSource, worldInfoKey: String, cardKey: String) = EntryField(
  worldInfoKey,
  CardKey.InExtensions(cardKey),
  Flag,
  get = { source in it.alsoScans },
  set = { scans -> copy(alsoScans = if (scans) alsoScans + source else alsoScans - source) },
)

internal val ENTRY_FIELDS: List<EntryField<*>> = listOf(
  EntryField("key", CardKey.Top("keys"), Texts, get = { it.keys }, set = { copy(keys = it) }),
  EntryField(
    "keysecondary",
    CardKey.Top("secondary_keys"),
    Texts,
    get = { it.secondaryKeys },
    set = { copy(secondaryKeys = it) },
  ),
  EntryField("comment", CardKey.Top("comment"), Text, get = { it.comment }, set = { copy(comment = it) }),
  EntryField("content", CardKey.Top("content"), Text, get = { it.content }, set = { copy(content = it) }),
  EntryField("constant", CardKey.Top("constant"), Flag, get = { it.constant }, set = { copy(constant = it) }),
  EntryField("selective", CardKey.Top("selective"), Flag, get = { it.selective }, set = { copy(selective = it) }),
  EntryField("order", CardKey.Top("insertion_order"), Number, get = { it.order }, set = { copy(order = it) }),
  EntryField(
    "disable",
    CardKey.Top("enabled"),
    Flag,
    cardCodec = InvertedFlag,
    get = { it.disabled },
    set = { copy(disabled = it) },
  ),
  EntryField(
    "vectorized",
    CardKey.InExtensions("vectorized"),
    Flag,
    get = { it.vectorized },
    set = { copy(vectorized = it) },
  ),
  EntryField(
    "selectiveLogic",
    CardKey.InExtensions("selectiveLogic"),
    indexOf(KeyLogic.entries),
    get = { it.keyLogic },
    set = { copy(keyLogic = it) },
  ),
  EntryField("addMemo", CardKey.InExtensions(ADD_MEMO_KEY), Flag, get = { it.addMemo }, set = { copy(addMemo = it) }),
  EntryField(
    WORLD_INFO_POSITION_KEY,
    CardKey.InExtensions(CARD_POSITION_KEY),
    indexOf(EntryPosition.entries),
    get = { it.position },
    set = { copy(position = it) },
  ),
  EntryField(
    "ignoreBudget",
    CardKey.InExtensions("ignore_budget"),
    Flag,
    get = { it.ignoreBudget },
    set = { copy(ignoreBudget = it) },
  ),
  EntryField(
    "excludeRecursion",
    CardKey.InExtensions("exclude_recursion"),
    Flag,
    get = { it.excludeRecursion },
    set = { copy(excludeRecursion = it) },
  ),
  EntryField(
    "preventRecursion",
    CardKey.InExtensions("prevent_recursion"),
    Flag,
    get = { it.preventRecursion },
    set = { copy(preventRecursion = it) },
  ),
  EntryField(
    "delayUntilRecursion",
    CardKey.InExtensions("delay_until_recursion"),
    NumberOrFlag,
    get = { it.delayUntilRecursion },
    set = { copy(delayUntilRecursion = it) },
  ),
  scans(ScanSource.PersonaDescription, "matchPersonaDescription", "match_persona_description"),
  scans(ScanSource.CharacterDescription, "matchCharacterDescription", "match_character_description"),
  scans(ScanSource.CharacterPersonality, "matchCharacterPersonality", "match_character_personality"),
  scans(ScanSource.CharacterDepthPrompt, "matchCharacterDepthPrompt", "match_character_depth_prompt"),
  scans(ScanSource.Scenario, "matchScenario", "match_scenario"),
  scans(ScanSource.CreatorNotes, "matchCreatorNotes", "match_creator_notes"),
  EntryField(
    "probability",
    CardKey.InExtensions("probability"),
    Number,
    get = { it.probability },
    set = { copy(probability = it) },
  ),
  EntryField(
    "useProbability",
    CardKey.InExtensions("useProbability"),
    Flag,
    get = { it.useProbability },
    set = { copy(useProbability = it) },
  ),
  EntryField("depth", CardKey.InExtensions("depth"), Number, get = { it.depth }, set = { copy(depth = it) }),
  EntryField(
    "role",
    CardKey.InExtensions("role"),
    indexOf(DepthRole.entries),
    get = { it.role },
    set = { copy(role = it) },
  ),
  EntryField(
    "outletName",
    CardKey.InExtensions("outlet_name"),
    Text,
    get = { it.outletName },
    set = { copy(outletName = it) },
  ),
  EntryField("group", CardKey.InExtensions("group"), Text, get = { it.group }, set = { copy(group = it) }),
  EntryField(
    "groupOverride",
    CardKey.InExtensions("group_override"),
    Flag,
    get = { it.groupOverride },
    set = { copy(groupOverride = it) },
  ),
  EntryField(
    "groupWeight",
    CardKey.InExtensions("group_weight"),
    Number,
    get = { it.groupWeight },
    set = { copy(groupWeight = it) },
  ),
  EntryField(
    "useGroupScoring",
    CardKey.InExtensions("use_group_scoring"),
    OptionalFlag,
    get = { it.useGroupScoring },
    set = { copy(useGroupScoring = it) },
  ),
  EntryField(
    "scanDepth",
    CardKey.InExtensions("scan_depth"),
    OptionalNumber,
    get = { it.scanDepth },
    set = { copy(scanDepth = it) },
  ),
  EntryField(
    "caseSensitive",
    CardKey.InExtensions("case_sensitive"),
    OptionalFlag,
    get = { it.caseSensitive },
    set = { copy(caseSensitive = it) },
  ),
  EntryField(
    "matchWholeWords",
    CardKey.InExtensions("match_whole_words"),
    OptionalFlag,
    get = { it.matchWholeWords },
    set = { copy(matchWholeWords = it) },
  ),
  EntryField(
    "automationId",
    CardKey.InExtensions("automation_id"),
    Text,
    get = { it.automationId },
    set = { copy(automationId = it) },
  ),
  EntryField(
    "sticky",
    CardKey.InExtensions("sticky"),
    OptionalNumber,
    get = { it.sticky },
    set = { copy(sticky = it) },
  ),
  EntryField(
    "cooldown",
    CardKey.InExtensions("cooldown"),
    OptionalNumber,
    get = { it.cooldown },
    set = { copy(cooldown = it) },
  ),
  EntryField("delay", CardKey.InExtensions("delay"), OptionalNumber, get = { it.delay }, set = { copy(delay = it) }),
  EntryField(
    "characterFilter",
    CardKey.InExtensions("character_filter"),
    Filter,
    get = { it.characterFilter },
    set = { copy(characterFilter = it) },
  ),
  EntryField(
    "triggers",
    CardKey.InExtensions("triggers"),
    Texts,
    get = { it.triggers },
    set = { copy(triggers = it) },
  ),
)

internal const val WORLD_INFO_POSITION_KEY = "position"
internal const val CARD_POSITION_KEY = "position"
internal const val EXTENSIONS_KEY = "extensions"
internal const val ADD_MEMO_KEY = "add_memo"
