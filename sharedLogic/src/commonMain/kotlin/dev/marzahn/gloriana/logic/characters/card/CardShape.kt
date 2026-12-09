package dev.marzahn.gloriana.logic.characters.card

import dev.marzahn.gloriana.logic.json.holds
import dev.marzahn.gloriana.logic.json.objectAt
import dev.marzahn.gloriana.logic.json.string
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

private const val SPEC_KEY = "spec"
private const val DATA_KEY = "data"

internal sealed interface CardShape {
  val root: JsonObject
  val fields: JsonObject
  val dataToKeep: JsonObject
  val rootToKeep: JsonObject
  val rootWithoutEmbeddedLorebook: JsonObject

  val embeddedLorebook: JsonObject?
    get() = fields[EMBEDDED_LOREBOOK_KEY] as? JsonObject

  val embeddedRegexScripts: List<JsonObject>
    get() = (fields.objectAt(EXTENSIONS_KEY)?.get(REGEX_SCRIPTS_KEY) as? JsonArray)
      ?.mapNotNull { (it as? JsonObject)?.takeIf(::isRecognizedRegexScript) }
      .orEmpty()

  val rootWithoutEmbeddedRegexScripts: JsonObject

  class Ccv1(override val root: JsonObject) : CardShape {
    override val fields: JsonObject = root
    override val dataToKeep = JsonObject(root.filterKeys { it in KEPT_CARD_KEYS })
    override val rootToKeep = JsonObject(root.filterKeys { it !in KEPT_CARD_KEYS })
    override val rootWithoutEmbeddedLorebook get() = JsonObject(root - EMBEDDED_LOREBOOK_KEY)
    override val rootWithoutEmbeddedRegexScripts get() = root
  }

  class WithData(override val root: JsonObject, override val fields: JsonObject) : CardShape {
    override val dataToKeep = fields
    override val rootToKeep = root
    override val rootWithoutEmbeddedLorebook get() =
      JsonObject(root + (DATA_KEY to JsonObject(fields - EMBEDDED_LOREBOOK_KEY)))
    override val rootWithoutEmbeddedRegexScripts: JsonObject
      get() {
        val extensions = fields.objectAt(EXTENSIONS_KEY) ?: return root
        val rawScripts = extensions[REGEX_SCRIPTS_KEY] as? JsonArray ?: return root
        val unparsed: List<JsonElement> = rawScripts.filterNot { it is JsonObject && isRecognizedRegexScript(it) }
        val cleanedExtensions = if (unparsed.isEmpty()) {
          JsonObject(extensions - REGEX_SCRIPTS_KEY)
        } else {
          JsonObject(extensions + (REGEX_SCRIPTS_KEY to JsonArray(unparsed)))
        }
        return JsonObject(root + (DATA_KEY to JsonObject(fields + (EXTENSIONS_KEY to cleanedExtensions))))
      }
  }

  companion object {
    fun of(root: JsonObject): CardShape {
      val data = root.objectAt(DATA_KEY)
        ?.takeIf { root.holds(SPEC_KEY) && it.string(CardTextField.Name.key) != null }
      return if (data != null) WithData(root, data) else Ccv1(root)
    }
  }
}

internal fun JsonObject.hasKnownSpec() = string(SPEC_KEY) in setOf(SPEC_V2, SPEC_V3)

private fun isRecognizedRegexScript(obj: JsonObject): Boolean =
  obj.string("scriptName") != null && obj.string("findRegex") != null && obj.string("replaceString") != null
