package dev.marzahn.gloriana.logic.regexscripts.storage

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.storage.StoredJson
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

internal const val REGEX_SCRIPTS_TABLE = "regex_scripts"
internal const val REGEX_SCRIPT_LINKS_TABLE = "regex_script_links"
internal const val REGEX_TARGET_CONSENT_TABLE = "regex_target_consent"

internal val RegexScriptsEntityType = EntityType(REGEX_SCRIPTS_TABLE)
internal val RegexScriptLinksEntityType = EntityType(REGEX_SCRIPT_LINKS_TABLE)
internal val RegexTargetConsentEntityType = EntityType(REGEX_TARGET_CONSENT_TABLE)

internal enum class RegexTargetKind {
  Character,
  Preset,
}

@Entity(
  tableName = REGEX_SCRIPTS_TABLE,
  primaryKeys = ["id"],
  indices = [Index("position")],
)
@TypeConverters(RegexScriptConverters::class)
internal data class RegexScriptEntity(
  @Embedded val script: RegexScript,
  val position: Long,
  val updatedAt: Long,
)

@Entity(
  tableName = REGEX_SCRIPT_LINKS_TABLE,
  primaryKeys = ["scriptId", "targetKind", "targetId"],
  foreignKeys = [ForeignKey(entity = RegexScriptEntity::class, parentColumns = ["id"], childColumns = ["scriptId"])],
  indices = [Index("targetId")],
)
@TypeConverters(RegexScriptConverters::class)
internal data class RegexScriptLinkEntity(
  val scriptId: Uuid,
  val targetKind: RegexTargetKind,
  val targetId: Uuid,
  val updatedAt: Long,
) {
  fun toTarget(): RegexScriptTarget = when (targetKind) {
    RegexTargetKind.Character -> RegexScriptTarget.Character(targetId)
    RegexTargetKind.Preset -> RegexScriptTarget.Preset(targetId)
  }

  companion object {
    fun kindOf(target: RegexScriptTarget): RegexTargetKind = when (target) {
      is RegexScriptTarget.Character -> RegexTargetKind.Character
      is RegexScriptTarget.Preset -> RegexTargetKind.Preset
    }

    fun of(scriptId: Uuid, target: RegexScriptTarget, updatedAt: Long) = RegexScriptLinkEntity(
      scriptId = scriptId,
      targetKind = kindOf(target),
      targetId = target.id,
      updatedAt = updatedAt,
    )
  }
}

@Entity(
  tableName = REGEX_TARGET_CONSENT_TABLE,
  primaryKeys = ["targetKind", "targetId"],
)
@TypeConverters(RegexScriptConverters::class)
internal data class RegexTargetConsentEntity(
  val targetKind: RegexTargetKind,
  val targetId: Uuid,
  val allowed: Boolean,
  val updatedAt: Long,
)

internal object RegexScriptConverters {
  @TypeConverter
  fun stringListToText(values: List<String>): String = StoredJson.encodeToString(values)

  @TypeConverter
  fun textToStringList(text: String): List<String> = StoredJson.decodeFromString(text)

  @TypeConverter
  fun intListToText(values: List<Int>): String = StoredJson.encodeToString(values)

  @TypeConverter
  fun textToIntList(text: String): List<Int> = StoredJson.decodeFromString(text)

  @TypeConverter
  fun scopeSetToText(values: Set<RegexScope>): String = StoredJson.encodeToString(values)

  @TypeConverter
  fun textToScopeSet(text: String): Set<RegexScope> = StoredJson.decodeFromString(text)

  @TypeConverter
  fun extraToText(extra: JsonObject): String = StoredJson.encodeToString(extra)

  @TypeConverter
  fun textToExtra(text: String): JsonObject = StoredJson.decodeFromString(text)

  @TypeConverter
  fun targetKindToText(kind: RegexTargetKind): String = when (kind) {
    RegexTargetKind.Character -> "character"
    RegexTargetKind.Preset -> "preset"
  }

  @TypeConverter
  fun textToTargetKind(text: String): RegexTargetKind = when (text) {
    "character" -> RegexTargetKind.Character
    "preset" -> RegexTargetKind.Preset
    else -> error("Unknown regex script target $text")
  }
}
