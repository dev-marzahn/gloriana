package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.regexscripts.RegexTiming
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

data class RegexSet(
  val id: Uuid,
  val name: String,
  val scripts: List<RegexScript> = emptyList(),
)

data class ListedRegexSet(
  val set: RegexSet,
  val chatCount: Int,
)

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
  val summarisationOnly: Boolean = false,
  val extra: JsonObject = JsonObject(emptyMap()),
) {
  val timing: RegexTiming
    get() = RegexTiming.fromFlags(markdownOnly, promptOnly, runOnEdit)
}
