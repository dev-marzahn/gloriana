package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.json.asString
import dev.marzahn.gloriana.logic.json.parsedElement
import dev.marzahn.gloriana.logic.json.quotedOrBareInt
import dev.marzahn.gloriana.logic.json.string
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScope
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.uuid.Uuid

sealed interface RegexScriptJsonRead {
  data class Parsed(val scripts: List<RegexScript>) : RegexScriptJsonRead

  data object NotRegexScripts : RegexScriptJsonRead
}

object RegexScriptJson {
  private val json = Json { prettyPrint = true }

  fun parse(
    text: String,
    newId: () -> Uuid,
    scopes: Set<RegexScope> = setOf(RegexScope.Global),
  ): RegexScriptJsonRead = when (val root = parsedElement(text)) {
    is JsonObject -> fromJsonObject(root, newId(), scopes)?.let { RegexScriptJsonRead.Parsed(listOf(it)) }
      ?: RegexScriptJsonRead.NotRegexScripts
    is JsonArray -> parseArray(root, newId, scopes)
    else -> RegexScriptJsonRead.NotRegexScripts
  }

  fun fromJsonObject(
    obj: JsonObject,
    id: Uuid,
    scopes: Set<RegexScope> = setOf(RegexScope.Global),
  ): RegexScript? {
    val scriptName = obj.string(KEY_SCRIPT_NAME)
    val findRegex = obj.string(KEY_FIND_REGEX)
    val replaceString = obj.string(KEY_REPLACE_STRING)
    return if (scriptName == null || findRegex == null || replaceString == null) {
      null
    } else {
      RegexScript(
        id = id,
        sourceId = obj.string(KEY_ID),
        scriptName = scriptName,
        findRegex = findRegex,
        replaceString = replaceString,
        trimStrings = (obj[KEY_TRIM_STRINGS] as? JsonArray)?.mapNotNull { it.asString() }.orEmpty(),
        placement = (obj[KEY_PLACEMENT] as? JsonArray)?.mapNotNull(::intOrNull).orEmpty(),
        disabled = obj.boolean(KEY_DISABLED) ?: false,
        markdownOnly = obj.boolean(KEY_MARKDOWN_ONLY) ?: false,
        promptOnly = obj.boolean(KEY_PROMPT_ONLY) ?: false,
        runOnEdit = obj.boolean(KEY_RUN_ON_EDIT) ?: false,
        substituteRegex = obj.substituteRegexInt(),
        minDepth = obj.nullableInt(KEY_MIN_DEPTH),
        maxDepth = obj.nullableInt(KEY_MAX_DEPTH),
        scopes = scopes,
        extra = extraFields(obj),
      )
    }
  }

  fun toJsonObject(script: RegexScript): JsonObject = JsonObject(
    linkedMapOf<String, JsonElement>().apply {
      put(KEY_ID, JsonPrimitive(script.sourceId ?: script.id.toString()))
      put(KEY_SCRIPT_NAME, JsonPrimitive(script.scriptName))
      put(KEY_FIND_REGEX, JsonPrimitive(script.findRegex))
      put(KEY_REPLACE_STRING, JsonPrimitive(script.replaceString))
      put(KEY_TRIM_STRINGS, JsonArray(script.trimStrings.map(::JsonPrimitive)))
      put(KEY_PLACEMENT, JsonArray(script.placement.map(::JsonPrimitive)))
      put(KEY_DISABLED, JsonPrimitive(script.disabled))
      put(KEY_MARKDOWN_ONLY, JsonPrimitive(script.markdownOnly))
      put(KEY_PROMPT_ONLY, JsonPrimitive(script.promptOnly))
      put(KEY_RUN_ON_EDIT, JsonPrimitive(script.runOnEdit))
      put(KEY_SUBSTITUTE_REGEX, script.extra[KEY_SUBSTITUTE_REGEX] ?: JsonPrimitive(script.substituteRegex))
      put(KEY_MIN_DEPTH, script.minDepth?.let(::JsonPrimitive) ?: JsonNull)
      put(KEY_MAX_DEPTH, script.maxDepth?.let(::JsonPrimitive) ?: JsonNull)
      script.extra.forEach { (key, value) -> if (key !in KNOWN_KEYS) put(key, value) }
    },
  )

  fun toJson(script: RegexScript): String = json.encodeToString(JsonObject.serializer(), toJsonObject(script))

  fun toJson(scripts: List<RegexScript>): String =
    json.encodeToString(JsonArray.serializer(), JsonArray(scripts.map(::toJsonObject)))

  private fun parseArray(
    array: JsonArray,
    newId: () -> Uuid,
    scopes: Set<RegexScope>,
  ): RegexScriptJsonRead {
    val parsed = array.mapNotNull { element ->
      (element as? JsonObject)?.let { fromJsonObject(it, newId(), scopes) }
    }
    return if (array.isEmpty() || parsed.size != array.size) {
      RegexScriptJsonRead.NotRegexScripts
    } else {
      RegexScriptJsonRead.Parsed(parsed)
    }
  }

  private fun JsonObject.substituteRegexInt(): Int =
    quotedOrBareInt(KEY_SUBSTITUTE_REGEX) ?: if (boolean(KEY_SUBSTITUTE_REGEX) == true) 1 else 0

  private fun extraFields(obj: JsonObject): JsonObject {
    val unknown = obj.filterKeys { it !in KNOWN_KEYS }
    val rawSubstitute = obj[KEY_SUBSTITUTE_REGEX]
    val preserveSubstitute = rawSubstitute != null && obj.quotedOrBareInt(KEY_SUBSTITUTE_REGEX) == null
    return JsonObject(if (preserveSubstitute) unknown + (KEY_SUBSTITUTE_REGEX to rawSubstitute) else unknown)
  }

  private fun JsonObject.boolean(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

  private fun JsonObject.nullableInt(key: String): Int? = when (val element = this[key]) {
    null, JsonNull -> null
    else -> intOrNull(element)
  }

  private fun intOrNull(element: JsonElement): Int? =
    (element as? JsonPrimitive)?.content?.toIntOrNull()

  private const val KEY_ID = "id"
  private const val KEY_SCRIPT_NAME = "scriptName"
  private const val KEY_FIND_REGEX = "findRegex"
  private const val KEY_REPLACE_STRING = "replaceString"
  private const val KEY_TRIM_STRINGS = "trimStrings"
  private const val KEY_PLACEMENT = "placement"
  private const val KEY_DISABLED = "disabled"
  private const val KEY_MARKDOWN_ONLY = "markdownOnly"
  private const val KEY_PROMPT_ONLY = "promptOnly"
  private const val KEY_RUN_ON_EDIT = "runOnEdit"
  private const val KEY_SUBSTITUTE_REGEX = "substituteRegex"
  private const val KEY_MIN_DEPTH = "minDepth"
  private const val KEY_MAX_DEPTH = "maxDepth"

  private val KNOWN_KEYS = setOf(
    KEY_ID,
    KEY_SCRIPT_NAME,
    KEY_FIND_REGEX,
    KEY_REPLACE_STRING,
    KEY_TRIM_STRINGS,
    KEY_PLACEMENT,
    KEY_DISABLED,
    KEY_MARKDOWN_ONLY,
    KEY_PROMPT_ONLY,
    KEY_RUN_ON_EDIT,
    KEY_SUBSTITUTE_REGEX,
    KEY_MIN_DEPTH,
    KEY_MAX_DEPTH,
  )
}
