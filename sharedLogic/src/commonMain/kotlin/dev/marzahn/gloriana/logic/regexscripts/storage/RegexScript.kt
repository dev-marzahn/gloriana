package dev.marzahn.gloriana.logic.regexscripts.storage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

@Serializable
enum class RegexScope {
  @SerialName("global")
  Global,

  @SerialName("character")
  Character,

  @SerialName("preset")
  Preset,

  @SerialName("summarisation")
  Summarisation,
}

data class RegexScript(
  val id: Uuid,
  val sourceId: String? = null,
  val scriptName: String,
  val findRegex: String,
  val replaceString: String,
  val trimStrings: List<String> = emptyList(),
  val placement: List<Int> = emptyList(),
  val disabled: Boolean = false,
  val markdownOnly: Boolean = false,
  val promptOnly: Boolean = false,
  val runOnEdit: Boolean = false,
  val substituteRegex: Int = 0,
  val minDepth: Int? = null,
  val maxDepth: Int? = null,
  val scopes: Set<RegexScope> = setOf(RegexScope.Global),
  val extra: JsonObject = JsonObject(emptyMap()),
)

sealed interface RegexScriptTarget {
  val id: Uuid

  data class Character(override val id: Uuid) : RegexScriptTarget

  data class Preset(override val id: Uuid) : RegexScriptTarget
}
