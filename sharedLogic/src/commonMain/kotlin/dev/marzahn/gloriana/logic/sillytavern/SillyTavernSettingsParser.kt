package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.json.arrayAt
import dev.marzahn.gloriana.logic.json.asString
import dev.marzahn.gloriana.logic.json.objectAt
import dev.marzahn.gloriana.logic.json.parsedElement
import dev.marzahn.gloriana.logic.json.string
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptJson
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

internal data class SillyTavernPersona(
  val avatarKey: String,
  val name: String,
  val description: String,
)

internal data class SillyTavernSettings(
  val personas: List<SillyTavernPersona>,
  val tagNamesById: Map<String, String>,
  val characterTagNamesByFile: Map<String, List<String>>,
  val regexScripts: List<RegexScript>,
) {
  companion object {
    val Empty = SillyTavernSettings(
      personas = emptyList(),
      tagNamesById = emptyMap(),
      characterTagNamesByFile = emptyMap(),
      regexScripts = emptyList(),
    )
  }
}

internal sealed interface SillyTavernSettingsRead {
  data class Parsed(val settings: SillyTavernSettings) : SillyTavernSettingsRead

  data object Damaged : SillyTavernSettingsRead
}

internal object SillyTavernSettingsParser {
  fun parse(text: String, ids: IdFactory): SillyTavernSettingsRead {
    val root = parsedElement(text) as? JsonObject ?: return SillyTavernSettingsRead.Damaged
    val tagNamesById = parseTags(root)
    return SillyTavernSettingsRead.Parsed(
      SillyTavernSettings(
        personas = parsePersonas(root),
        tagNamesById = tagNamesById,
        characterTagNamesByFile = parseTagMap(root, tagNamesById),
        regexScripts = parseRegexScripts(root, ids),
      ),
    )
  }

  private fun parsePersonas(root: JsonObject): List<SillyTavernPersona> {
    val powerUser = root.objectAt("power_user")
    val personasObj = powerUser?.objectAt("personas").orEmpty()
    val descriptionsObj = powerUser?.objectAt("persona_descriptions")
    return personasObj.entries.mapNotNull { (avatarKey, nameElement) ->
      val name = nameElement.asString()?.trim().orEmpty()
      val description = (descriptionsObj?.get(avatarKey) as? JsonObject)?.string("description").orEmpty()
      name.takeIf { it.isNotEmpty() }?.let { SillyTavernPersona(avatarKey, it, description) }
    }
  }

  private fun parseTags(root: JsonObject): Map<String, String> = buildMap {
    for (element in root.arrayAt("tags")) {
      val obj = element as? JsonObject ?: continue
      val id = obj.string("id")?.trim().orEmpty()
      val name = obj.string("name")?.trim().orEmpty()
      if (id.isNotEmpty() && name.isNotEmpty()) put(id, name)
    }
  }

  private fun parseTagMap(
    root: JsonObject,
    tagNamesById: Map<String, String>,
  ): Map<String, List<String>> = buildMap {
    for ((fileName, element) in root.objectAt("tag_map").orEmpty()) {
      val tagIds = (element as? JsonArray)?.mapNotNull { it.asString() }.orEmpty()
      val resolved = tagIds.mapNotNull { tagNamesById[it] }
      if (resolved.isNotEmpty()) put(fileName, resolved)
    }
  }

  private fun parseRegexScripts(root: JsonObject, ids: IdFactory): List<RegexScript> =
    root.objectAt("extension_settings")?.arrayAt("regex").orEmpty().mapNotNull { element ->
      (element as? JsonObject)?.let { RegexScriptJson.fromJsonObject(it, ids.newId()) }
    }
}
