package dev.marzahn.gloriana.logic.regexscripts.storage

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Relation
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.storage.StoredJson
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

internal const val REGEX_SETS_TABLE = "regex_sets"
internal const val REGEX_SET_SCRIPTS_TABLE = "regex_set_scripts"
internal const val CHAT_REGEX_SETS_TABLE = "chat_regex_sets"

internal val RegexSetsEntityType = EntityType(REGEX_SETS_TABLE)
internal val RegexSetScriptsEntityType = EntityType(REGEX_SET_SCRIPTS_TABLE)
internal val ChatRegexSetsEntityType = EntityType(CHAT_REGEX_SETS_TABLE)

@Entity(
  tableName = REGEX_SETS_TABLE,
  primaryKeys = ["id"],
  indices = [Index("position")],
)
internal data class RegexSetEntity(
  val id: Uuid,
  val name: String,
  val position: Long,
  val updatedAt: Long,
)

@Entity(
  tableName = REGEX_SET_SCRIPTS_TABLE,
  primaryKeys = ["id"],
  foreignKeys = [ForeignKey(entity = RegexSetEntity::class, parentColumns = ["id"], childColumns = ["setId"])],
  indices = [Index("setId")],
)
@TypeConverters(RegexScriptConverters::class)
internal data class RegexScriptEntity(
  @Embedded val script: RegexScript,
  val setId: Uuid,
  val position: Long,
  val updatedAt: Long,
)

@Entity(
  tableName = CHAT_REGEX_SETS_TABLE,
  primaryKeys = ["chatId", "setId"],
  foreignKeys = [ForeignKey(entity = RegexSetEntity::class, parentColumns = ["id"], childColumns = ["setId"])],
  indices = [Index("setId"), Index("chatId", "attachedAt")],
)
internal data class ChatRegexSetEntity(
  val chatId: Uuid,
  val setId: Uuid,
  val attachedAt: Long,
  val updatedAt: Long,
)

internal data class RegexSetRows(
  @Embedded val set: RegexSetEntity,
  @Relation(parentColumn = "id", entityColumn = "setId") val scripts: List<RegexScriptEntity>,
) {
  fun toRegexSet() = RegexSet(
    id = set.id,
    name = set.name,
    scripts = scripts.sortedBy { it.position }.map(RegexScriptEntity::script),
  )
}

internal data class SetChatCount(
  val setId: Uuid,
  val chatCount: Int,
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
  fun extraToText(extra: JsonObject): String = StoredJson.encodeToString(extra)

  @TypeConverter
  fun textToExtra(text: String): JsonObject = StoredJson.decodeFromString(text)
}
