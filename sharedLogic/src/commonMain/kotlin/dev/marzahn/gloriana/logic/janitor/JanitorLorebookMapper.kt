package dev.marzahn.gloriana.logic.janitor

import dev.marzahn.gloriana.logic.json.parsedElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

private const val DEFAULT_BOOK_DEPTH = 3
private const val DEFAULT_INSERTION_ORDER = 100
private const val DEFAULT_SCAN_DEPTH = 100
private const val DEFAULT_TOKEN_BUDGET = 2048
private const val DEFAULT_PROBABILITY = 100
private const val DEFAULT_GROUP_WEIGHT = 100

internal fun mergeJanitorLorebooks(
  books: List<JanitorScriptPayloadDto>,
  characterName: String,
): JsonObject? {
  val entries = mutableListOf<JsonObject>()
  val descriptions = mutableListOf<String>()
  var bookName: String? = null

  for (book in books) {
    if (bookName == null) {
      bookName = book.title?.trim()?.takeIf(String::isNotEmpty)
    }
    book.description?.trim()?.takeIf(String::isNotEmpty)?.let(descriptions::add)
    val settings = unwrapJsonString(book.settings) as? JsonObject
    val defaultDepth = (settings?.get("depth") as? JsonPrimitive)?.intOrNull ?: DEFAULT_BOOK_DEPTH
    for (raw in parseScriptEntries(book.script)) {
      entries.add(toCharacterBookEntry(raw, entries.size, defaultDepth))
    }
  }
  if (entries.isEmpty()) return null

  return buildJsonObject {
    put("name", bookName ?: "$characterName's Lorebook")
    put("description", descriptions.joinToString("\n\n"))
    put("scan_depth", DEFAULT_SCAN_DEPTH)
    put("token_budget", DEFAULT_TOKEN_BUDGET)
    put("recursive_scanning", true)
    put("extensions", JsonObject(emptyMap()))
    put("entries", JsonArray(entries))
  }
}

private fun parseScriptEntries(element: JsonElement?): List<JsonObject> =
  when (val resolved = unwrapJsonString(element)) {
  is JsonArray -> resolved.mapNotNull { it as? JsonObject }
  is JsonObject -> resolved.entries
    .sortedWith(
      compareBy<Map.Entry<String, JsonElement>> { it.key.toIntOrNull() ?: Int.MAX_VALUE }
        .thenBy { it.key },
    )
    .mapNotNull { it.value as? JsonObject }
  else -> emptyList()
}

private fun unwrapJsonString(element: JsonElement?): JsonElement? = when {
  element == null -> null
  element is JsonPrimitive && element.isString -> parsedElement(element.content)
  else -> element
}

private fun toCharacterBookEntry(raw: JsonObject, index: Int, defaultDepth: Int): JsonObject {
  val reader = EntryReader(raw, raw["extensions"] as? JsonObject ?: JsonObject(emptyMap()))
  val positionNumeric = reader.positionIndex()
  val caseSensitive = reader.bool("case_sensitive", "caseSensitive") ?: false
  val insertionOrder = reader.int("order", "insertion_order", "insertionOrder") ?: DEFAULT_INSERTION_ORDER
  val secondaryKeys = reader.strings("keysecondary", "secondaryKeys", "secondary_keys")
  return buildJsonObject {
    put("id", index)
    put("keys", JsonArray(reader.strings("key", "keys", "keywords").map(::JsonPrimitive)))
    put("secondary_keys", JsonArray(secondaryKeys.map(::JsonPrimitive)))
    put("comment", reader.nonEmptyString("comment", "name").orEmpty())
    put("content", reader.string("content", "entry", "text").orEmpty())
    put("constant", (reader.bool("constant") == true) || reader.string("activationMode") == "constant")
    put("selective", reader.bool("selective") ?: true)
    put("insertion_order", insertionOrder)
    put("enabled", reader.bool("enabled", "active") != false)
    put("position", if (positionNumeric == 0) "before_char" else "after_char")
    put("case_sensitive", caseSensitive)
    put("extensions", buildEntryExtensions(reader, positionNumeric, caseSensitive, defaultDepth, index))
  }
}

private fun buildEntryExtensions(
  reader: EntryReader,
  positionIndex: Int,
  caseSensitive: Boolean,
  defaultDepth: Int,
  displayIndex: Int,
): JsonObject = buildJsonObject {
  put("position", positionIndex)
  put("exclude_recursion", reader.boolOr(false, "exclude_recursion"))
  put("prevent_recursion", reader.boolOr(false, "prevent_recursion"))
  put("delay_until_recursion", reader.intOr(0, "delay_until_recursion"))
  put("probability", reader.intOr(DEFAULT_PROBABILITY, "probability"))
  put("useProbability", reader.boolOr(true, "useProbability"))
  put("depth", reader.intOr(defaultDepth, "depth"))
  put("selectiveLogic", reader.intOr(0, "selectiveLogic"))
  put("group", reader.string("group").orEmpty())
  put("group_weight", reader.intOr(DEFAULT_GROUP_WEIGHT, "group_weight"))
  put("vectorized", reader.boolOr(false, "vectorized"))
  put("case_sensitive", caseSensitive)
  reader.int("scan_depth")?.let { put("scan_depth", it) }
  reader.bool("match_whole_words", "matchWholeWords")?.let { put("match_whole_words", it) }
  reader.int("delay")?.let { put("delay", it) }
  reader.int("sticky")?.let { put("sticky", it) }
  reader.int("cooldown")?.let { put("cooldown", it) }
  put("display_index", displayIndex)
}

private class EntryReader(private val raw: JsonObject, private val ext: JsonObject) {
  fun string(vararg keys: String): String? =
    keys.firstNotNullOfOrNull { (raw[it] as? JsonPrimitive)?.contentOrNull }
      ?: keys.firstNotNullOfOrNull { (ext[it] as? JsonPrimitive)?.contentOrNull }

  fun nonEmptyString(vararg keys: String): String? =
    keys.firstNotNullOfOrNull { (raw[it] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotEmpty) }

  fun bool(vararg keys: String): Boolean? =
    keys.firstNotNullOfOrNull { (raw[it] as? JsonPrimitive)?.booleanOrNull }
      ?: keys.firstNotNullOfOrNull { (ext[it] as? JsonPrimitive)?.booleanOrNull }

  fun boolOr(default: Boolean, vararg keys: String): Boolean = bool(*keys) ?: default

  fun int(vararg keys: String): Int? =
    keys.firstNotNullOfOrNull { (raw[it] as? JsonPrimitive)?.intOrNull }
      ?: keys.firstNotNullOfOrNull { (ext[it] as? JsonPrimitive)?.intOrNull }

  fun intOr(default: Int, vararg keys: String): Int = int(*keys) ?: default

  fun strings(vararg keys: String): List<String> = when (val element = keys.firstNotNullOfOrNull { raw[it] }) {
    is JsonArray -> element.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
    is JsonPrimitive -> element.contentOrNull?.split(',')?.map(String::trim)?.filter(String::isNotEmpty).orEmpty()
    else -> emptyList()
  }

  fun positionIndex(): Int {
    val extInt = (ext["position"] as? JsonPrimitive)?.intOrNull
    val topPrimitive = raw["position"] as? JsonPrimitive
    return when {
      extInt != null -> extInt
      topPrimitive?.intOrNull != null -> topPrimitive.intOrNull ?: 1
      topPrimitive?.contentOrNull == "before_char" -> 0
      else -> 1
    }
  }
}
