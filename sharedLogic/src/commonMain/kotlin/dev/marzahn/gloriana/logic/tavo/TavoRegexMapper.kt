package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.json.parsedElement
import dev.marzahn.gloriana.logic.regexscripts.RegexPlacement
import dev.marzahn.gloriana.logic.regexscripts.RegexSubstituteMode
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun TavoRegexRow.toRegexSet(ids: IdFactory): TavoMapResult<RegexSet> = mappingTavo {
  val trimmedName = name.trim()
  if (trimmedName.isEmpty()) throw TavoMappingException(TavoItemFailure.Damaged)
  val array = parseEntriesArray(entriesJson) ?: throw TavoMappingException(TavoItemFailure.Damaged)
  val scripts = array.map { element ->
    val obj = element as? JsonObject ?: throw TavoMappingException(TavoItemFailure.Damaged)
    mapRegexScript(obj, ids)
  }
  RegexSet(id = ids.newId(), name = trimmedName, scripts = scripts)
}

private fun parseEntriesArray(entriesJson: String): JsonArray? =
  if (entriesJson.isBlank()) JsonArray(emptyList()) else parsedElement(entriesJson) as? JsonArray

private fun mapRegexScript(obj: JsonObject, ids: IdFactory): RegexScript {
  val timing = parseTiming(obj.stringOrNull("timing"))
  return RegexScript(
    id = ids.newId(),
    sourceId = obj.stringOrNull("identifier")?.takeIf { it.isNotBlank() },
    scriptName = obj.stringOrNull("name").orEmpty(),
    findRegex = obj.stringOrNull("findRegex").orEmpty(),
    replaceString = obj.stringOrNull("replaceString").orEmpty(),
    trimStrings = obj.stringList("trimStrings"),
    placement = parsePlacements(obj["placements"]),
    disabled = !(obj.boolOrNull("enabled") ?: true),
    markdownOnly = timing.markdownOnly,
    promptOnly = timing.promptOnly,
    runOnEdit = timing.runOnEdit,
    substituteRegex = parseSubstitution(obj.stringOrNull("substitution")),
    minDepth = obj.intOrNull("minDepth"),
    maxDepth = obj.intOrNull("maxDepth"),
  )
}

private fun parsePlacements(element: JsonElement?): List<Int> = when (element) {
  null, JsonNull -> emptyList()
  is JsonArray -> element.map { item ->
    val raw = (item as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content
      ?: throw TavoMappingException(TavoItemFailure.Damaged)
    when (raw) {
      "user" -> RegexPlacement.UserInput.code
      "char" -> RegexPlacement.AiOutput.code
      "lorebook", "worldInfo" -> RegexPlacement.WorldInfo.code
      "reasoning" -> RegexPlacement.Reasoning.code
      else -> throw TavoMappingException(TavoItemFailure.UnknownEnumValue("placements", raw))
    }
  }
  else -> throw TavoMappingException(TavoItemFailure.Damaged)
}

private data class TavoRegexTiming(
  val markdownOnly: Boolean,
  val promptOnly: Boolean,
  val runOnEdit: Boolean,
)

private fun parseTiming(raw: String?): TavoRegexTiming = when (raw) {
  null, "", "receive" -> TavoRegexTiming(markdownOnly = false, promptOnly = false, runOnEdit = false)
  "display" -> TavoRegexTiming(markdownOnly = true, promptOnly = false, runOnEdit = false)
  "send" -> TavoRegexTiming(markdownOnly = false, promptOnly = true, runOnEdit = false)
  "sendAndDisplay" -> TavoRegexTiming(markdownOnly = true, promptOnly = true, runOnEdit = false)
  "editAndReceive" -> TavoRegexTiming(markdownOnly = false, promptOnly = false, runOnEdit = true)
  else -> throw TavoMappingException(TavoItemFailure.UnknownEnumValue("timing", raw))
}

private fun parseSubstitution(raw: String?): Int = when (raw) {
  null, "", "none" -> RegexSubstituteMode.None.code
  "raw" -> RegexSubstituteMode.Raw.code
  "escaped" -> RegexSubstituteMode.Escaped.code
  else -> throw TavoMappingException(TavoItemFailure.UnknownEnumValue("substitution", raw))
}
