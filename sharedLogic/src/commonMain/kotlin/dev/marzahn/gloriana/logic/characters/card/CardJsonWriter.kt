package dev.marzahn.gloriana.logic.characters.card

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterNote
import dev.marzahn.gloriana.logic.characters.NoteRole
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.json.objectAt
import dev.marzahn.gloriana.logic.json.orNone
import dev.marzahn.gloriana.logic.json.string
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val SPEC_KEY = "spec"
private const val SPEC_VERSION_KEY = "spec_version"
private const val DATA_KEY = "data"

internal enum class CardSpec(val spec: String, val version: String) {
  V3(SPEC_V3, "3.0"),
  V2(SPEC_V2, "2.0"),
}

internal data class CardToWrite(
  val fields: CharacterFields,
  val pronouns: Pronouns,
  val verbatim: JsonObject,
  val assets: List<CardAssetEntry>,
  val embeddedLorebook: JsonObject?,
  val embeddedRegexScripts: List<JsonObject>,
)

internal data class CardToKeep(
  val fields: CharacterFields,
  val pronouns: Pronouns,
  val verbatim: JsonObject,
  val savedKeys: Map<String, JsonElement>,
)

internal object CardJsonWriter {
  fun write(card: CardToWrite, spec: CardSpec): JsonObject {
    val shape = CardShape.of(card.verbatim)
    val keptData = (shape as? CardShape.WithData)?.fields.orNone()
    val data = keptData + modelled(card.fields, card.pronouns, keptData, card.embeddedRegexScripts) + mapOf(
      TAGS_KEY to (shape.fields[TAGS_KEY] as? JsonArray ?: JsonArray(emptyList())),
      ASSETS_KEY to JsonArray(card.assets.map(CardAssetEntry::toJson)),
    ) + listOfNotNull(card.embeddedLorebook?.let { EMBEDDED_LOREBOOK_KEY to it })
    return card(card.verbatim, card.fields, spec, data)
  }

  fun keptAfterSave(card: CardToKeep): JsonObject {
    val shape = CardShape.of(card.verbatim)
    val data = shape.dataToKeep + modelled(card.fields, card.pronouns, shape.dataToKeep) + card.savedKeys
    return card(shape.rootToKeep, card.fields, CardSpec.V3, data)
  }

  private fun card(verbatim: JsonObject, fields: CharacterFields, spec: CardSpec, data: Map<String, JsonElement>) =
    JsonObject(
      verbatim + CardTextField.entries.filter { it.inCcv1 }.associate { it.key to text(it.of(fields)) } + mapOf(
        SPEC_KEY to JsonPrimitive(spec.spec),
        SPEC_VERSION_KEY to JsonPrimitive(spec.version),
        DATA_KEY to JsonObject(data),
      ),
    )

  private fun modelled(
    fields: CharacterFields,
    pronouns: Pronouns,
    keptData: JsonObject,
    embeddedRegexScripts: List<JsonObject> = emptyList(),
  ): Map<String, JsonElement> =
    CardTextField.entries.associate { it.key to text(it.of(fields)) } +
      CardListField.entries.associate { field -> field.key to JsonArray(field.of(fields).map(::text)) } +
      (
        EXTENSIONS_KEY to
          extensions(keptData.objectAt(EXTENSIONS_KEY).orNone(), fields.characterNote, pronouns, embeddedRegexScripts)
        )

  private fun extensions(
    kept: JsonObject,
    note: CharacterNote?,
    pronouns: Pronouns,
    embeddedRegexScripts: List<JsonObject>,
  ): JsonObject {
    val extensions = kept.toMutableMap()
    if (note == null) {
      extensions.remove(DEPTH_PROMPT_KEY)
    } else {
      extensions[DEPTH_PROMPT_KEY] = depthPrompt(kept.objectAt(DEPTH_PROMPT_KEY).orNone(), note)
    }
    val gloriana = kept.objectAt(GLORIANA_KEY).orEmpty().toMutableMap()
    if (pronouns.isEmpty) gloriana.remove(PRONOUNS_KEY) else gloriana[PRONOUNS_KEY] = pronounsJson(pronouns)
    if (gloriana.isEmpty()) extensions.remove(GLORIANA_KEY) else extensions[GLORIANA_KEY] = JsonObject(gloriana)
    val keptRawScripts = (kept[REGEX_SCRIPTS_KEY] as? JsonArray).orEmpty()
    val combinedScripts = embeddedRegexScripts + keptRawScripts
    if (combinedScripts.isNotEmpty()) {
      extensions[REGEX_SCRIPTS_KEY] = JsonArray(combinedScripts)
    }
    return JsonObject(extensions)
  }

  private fun depthPrompt(kept: JsonObject, note: CharacterNote) = JsonObject(
    kept + mapOf(
      DepthPromptKey.Prompt.key to text(note.text),
      DepthPromptKey.Depth.key to JsonPrimitive(note.depth),
      DepthPromptKey.Role.key to text(roleOnCard(kept, note.role)),
    ),
  )

  private fun roleOnCard(kept: JsonObject, role: NoteRole): String =
    kept.string(DepthPromptKey.Role.key)?.takeIf { NoteRole.fromCard(it) == role } ?: role.cardValue

  private fun pronounsJson(pronouns: Pronouns) = JsonObject(
    PronounForm.entries
      .mapNotNull { form -> form.valueIn(pronouns)?.let { form.cardKeyAndMacroName to text(it) } }
      .toMap(),
  )

  private fun text(value: String) = JsonPrimitive(value)
}
