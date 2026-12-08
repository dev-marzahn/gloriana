package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.json.parsedElement
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.EntryPlacement
import dev.marzahn.gloriana.logic.presets.EntryRole
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.PresetEntry
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

internal fun TavoPresetRow.toPresetContent(ids: IdFactory): TavoMapResult<PresetContent> = mappingTavo {
  PresetContent(
    rows = mapPresetEntries(entriesJson, ids),
    wrappers = mapWrapperPrompts(basicPromptsJson),
    continuePostfix = ContinuePostfix.Space,
  )
}

private fun mapWrapperPrompts(basicPromptsJson: String): WrapperPrompts {
  val obj = if (basicPromptsJson.isBlank()) {
    JsonObject(emptyMap())
  } else {
    parsedElement(basicPromptsJson) as? JsonObject ?: throw TavoMappingException(TavoItemFailure.Damaged)
  }
  val mapped = buildMap {
    obj.stringOrNull("chatStart")?.let { put(WrapperPrompt.NewChat, it) }
    obj.stringOrNull("continueNudge")?.let { put(WrapperPrompt.ContinueNudge, it) }
    obj.stringOrNull("exampleMessageStart")?.let { put(WrapperPrompt.NewExampleChat, it) }
    obj.stringOrNull("groupChatStart")?.let { put(WrapperPrompt.NewGroupChat, it) }
    obj.stringOrNull("groupNudge")?.let { put(WrapperPrompt.GroupNudge, it) }
    obj.stringOrNull("impersonation")?.let { put(WrapperPrompt.Impersonation, it) }
    obj.stringOrNull("lorebook")?.let { put(WrapperPrompt.WorldInfoFormat, it) }
    obj.stringOrNull("persona")?.let { put(WrapperPrompt.PersonaDescription, it) }
    obj.stringOrNull("personality")?.let { put(WrapperPrompt.PersonalityFormat, it) }
    obj.stringOrNull("scenario")?.let { put(WrapperPrompt.ScenarioFormat, it) }
  }
  return WrapperPrompts.of(mapped)
}

private fun mapPresetEntries(entriesJson: String, ids: IdFactory): List<PresetEntry> {
  val array = if (entriesJson.isBlank()) {
    JsonArray(emptyList())
  } else {
    parsedElement(entriesJson) as? JsonArray ?: throw TavoMappingException(TavoItemFailure.Damaged)
  }
  return array.map { element ->
    val obj = element as? JsonObject ?: throw TavoMappingException(TavoItemFailure.Damaged)
    mapPresetEntry(obj, ids)
  }
}

private fun mapPresetEntry(obj: JsonObject, ids: IdFactory): PresetEntry = PresetEntry(
  id = ids.newId(),
  identifier = obj.stringOrNull("identifier").orEmpty(),
  name = obj.stringOrNull("name").orEmpty(),
  text = obj.stringOrNull("content").orEmpty(),
  filledByApp = parseEntryType(obj.stringOrNull("type")),
  enabled = obj.boolOrNull("enabled") ?: obj.boolOrNull("active") ?: true,
  role = parseEntryRole(obj.stringOrNull("role")),
  placement = parseEntryPlacement(obj.stringOrNull("injectionPosition"), obj.intOrNull("injectionDepth")),
)

private fun parseEntryRole(raw: String?): EntryRole = when (raw) {
  null, "", "system" -> EntryRole.System
  "user" -> EntryRole.User
  "assistant" -> EntryRole.Assistant
  else -> throw TavoMappingException(TavoItemFailure.UnknownEnumValue("role", raw))
}

private fun parseEntryType(raw: String?): Boolean = when (raw) {
  null, "", "builtin", "custom" -> false
  "marker" -> true
  else -> throw TavoMappingException(TavoItemFailure.UnknownEnumValue("type", raw))
}

private fun parseEntryPlacement(raw: String?, depth: Int?): EntryPlacement = when (raw) {
  null, "", "relative" -> EntryPlacement.Relative
  "absolute" -> EntryPlacement.InChat(depth = (depth ?: 0).coerceAtLeast(0))
  else -> throw TavoMappingException(TavoItemFailure.UnknownEnumValue("injectionPosition", raw))
}
