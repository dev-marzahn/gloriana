package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.json.parsedElement
import dev.marzahn.gloriana.logic.lorebook.DepthRole
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.KeyLogic
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

private const val DEFAULT_LOREBOOK_ORDER = 100
private const val DEFAULT_LOREBOOK_PROBABILITY = 100
private const val DEFAULT_LOREBOOK_DEPTH = 4
private const val DEFAULT_GROUP_WEIGHT = 100
private val REGEX_KEY_SHAPED = Regex("^/([\\w\\W]+?)/([gimsuy]*)$")

internal fun TavoLorebookRow.toLorebook(ids: IdFactory): TavoMapResult<Lorebook> = mappingTavo {
  val trimmedName = name.trim()
  if (trimmedName.isEmpty()) throw TavoMappingException(TavoItemFailure.Damaged)
  val array = parseEntriesArray(entriesJson) ?: throw TavoMappingException(TavoItemFailure.Damaged)
  val entries = array.map { element ->
    val obj = element as? JsonObject ?: throw TavoMappingException(TavoItemFailure.Damaged)
    LorebookEntry(ids.newId(), mapLorebookEntry(obj))
  }
  Lorebook(id = ids.newId(), name = trimmedName, global = false, entries = entries)
}

private fun parseEntriesArray(entriesJson: String): JsonArray? =
  if (entriesJson.isBlank()) JsonArray(emptyList()) else parsedElement(entriesJson) as? JsonArray

private fun mapLorebookEntry(obj: JsonObject): LorebookEntryFields {
  val (selective, keyLogic) = parseKeyLogic(obj.stringOrNull("secondaryKeywordStrategy"))
  val constant = parseStrategy(obj.stringOrNull("strategy"))
  val position = parsePosition(obj.stringOrNull("injectionPosition"))
  val role = parseDepthRole(obj.stringOrNull("injectionRole"))
  val useRegex = obj.boolOrNull("useRegex") ?: false
  val caseSensitive = obj.boolOrNull("caseSensitive")
  return LorebookEntryFields(
    keys = formatKeys(obj.stringList("keywords"), useRegex, caseSensitive),
    secondaryKeys = formatKeys(obj.stringList("secondaryKeywords"), useRegex, caseSensitive),
    comment = obj.stringOrNull("name").orEmpty(),
    content = obj.stringOrNull("content").orEmpty(),
    constant = constant,
    selective = selective,
    keyLogic = keyLogic,
    order = obj.intOrNull("order") ?: obj.intOrNull("insertionOrder") ?: DEFAULT_LOREBOOK_ORDER,
    position = position,
    disabled = !(obj.boolOrNull("enabled") ?: true),
    excludeRecursion = obj.boolOrNull("excludeRecursion") ?: false,
    preventRecursion = obj.boolOrNull("preventRecursion") ?: false,
    delayUntilRecursion = obj.intOrNull("delayUntilRecursion") ?: 0,
    probability = obj.intOrNull("probability") ?: DEFAULT_LOREBOOK_PROBABILITY,
    depth = obj.intOrNull("injectionDepth") ?: DEFAULT_LOREBOOK_DEPTH,
    role = role,
    group = obj.stringOrNull("groupName").orEmpty(),
    groupOverride = obj.boolOrNull("groupOverride") ?: false,
    groupWeight = obj.intOrNull("groupWeight") ?: DEFAULT_GROUP_WEIGHT,
    useGroupScoring = obj.boolOrNull("useGroupScoring"),
    scanDepth = obj.intOrNull("scanDepth"),
    caseSensitive = caseSensitive,
    matchWholeWords = obj.boolOrNull("matchWholeWord"),
    sticky = obj.intOrNull("sticky"),
    cooldown = obj.intOrNull("cooldown"),
    delay = obj.intOrNull("delay"),
  )
}

private fun parseKeyLogic(raw: String?): Pair<Boolean, KeyLogic> = when (raw) {
  null, "", "none" -> false to KeyLogic.AndAny
  "andAny" -> true to KeyLogic.AndAny
  "notAll" -> true to KeyLogic.NotAll
  "notAny" -> true to KeyLogic.NotAny
  "andAll" -> true to KeyLogic.AndAll
  else -> throw TavoMappingException(TavoItemFailure.UnknownEnumValue("secondaryKeywordStrategy", raw))
}

private fun parseStrategy(raw: String?): Boolean = when (raw) {
  null, "", "keyword" -> false
  "constant" -> true
  else -> throw TavoMappingException(TavoItemFailure.UnknownEnumValue("strategy", raw))
}

private fun parsePosition(raw: String?): EntryPosition = when (raw) {
  null, "", "lorebookBefore" -> EntryPosition.BeforeCharacter
  "lorebookAfter" -> EntryPosition.AfterCharacter
  "atDepth" -> EntryPosition.AtDepth
  else -> throw TavoMappingException(TavoItemFailure.UnknownEnumValue("injectionPosition", raw))
}

private fun parseDepthRole(raw: String?): DepthRole = when (raw) {
  null, "", "system" -> DepthRole.System
  "user" -> DepthRole.User
  "assistant" -> DepthRole.Assistant
  else -> throw TavoMappingException(TavoItemFailure.UnknownEnumValue("injectionRole", raw))
}

private fun formatKeys(keys: List<String>, useRegex: Boolean, caseSensitive: Boolean?): List<String> {
  if (!useRegex) return keys
  val flags = if (caseSensitive == true) "" else "i"
  return keys.map { key ->
    if (REGEX_KEY_SHAPED.matches(key) || key.isEmpty()) key else "/${key.replace("/", "\\/")}/$flags"
  }
}
