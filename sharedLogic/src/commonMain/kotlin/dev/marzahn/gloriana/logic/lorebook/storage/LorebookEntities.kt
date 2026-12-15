package dev.marzahn.gloriana.logic.lorebook.storage

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookTimedState
import dev.marzahn.gloriana.logic.lorebook.TimedEffect
import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.storage.StoredJson
import dev.marzahn.gloriana.logic.storage.nameSortKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

internal const val LOREBOOKS_TABLE = "lorebooks"
internal const val LOREBOOK_ENTRIES_TABLE = "lorebook_entries"
internal const val LOREBOOK_ATTACHMENTS_TABLE = "lorebook_attachments"
internal const val LOREBOOK_TIMED_STATES_TABLE = "lorebook_timed_states"

internal val LorebooksEntityType = EntityType(LOREBOOKS_TABLE)
internal val LorebookEntriesEntityType = EntityType(LOREBOOK_ENTRIES_TABLE)
internal val LorebookAttachmentsEntityType = EntityType(LOREBOOK_ATTACHMENTS_TABLE)
internal val LorebookTimedStatesEntityType = EntityType(LOREBOOK_TIMED_STATES_TABLE)

private val EveryFieldJson = Json(from = StoredJson) { encodeDefaults = true }

@Entity(
  tableName = LOREBOOKS_TABLE,
  indices = [Index("createdAt"), Index("nameSortKey", "name", "id"), Index("folderId"), Index("favourite")],
)
@TypeConverters(LorebookConverters::class)
internal data class LorebookEntity(
  @PrimaryKey val id: Uuid,
  val name: String,
  val global: Boolean,
  val extra: JsonObject,
  val createdAt: Long,
  val updatedAt: Long,
  val folderId: Uuid? = null,
  @ColumnInfo(defaultValue = "0") val favourite: Boolean = false,
  @ColumnInfo(defaultValue = "''") val tagsText: String = "",
  @ColumnInfo(defaultValue = "''") val nameSortKey: String = nameSortKey(name),
)

@Entity(
  tableName = LOREBOOK_ENTRIES_TABLE,
  foreignKeys = [ForeignKey(entity = LorebookEntity::class, parentColumns = ["id"], childColumns = ["lorebookId"])],
  indices = [Index("lorebookId")],
)
@TypeConverters(LorebookConverters::class)
internal data class LorebookEntryEntity(
  @PrimaryKey val id: Uuid,
  val lorebookId: Uuid,
  val indexInBook: Int,
  val fields: LorebookEntryFields,
  val updatedAt: Long,
)

@Entity(
  tableName = LOREBOOK_ATTACHMENTS_TABLE,
  primaryKeys = ["lorebookId", "targetId"],
  foreignKeys = [ForeignKey(entity = LorebookEntity::class, parentColumns = ["id"], childColumns = ["lorebookId"])],
  indices = [Index("targetId")],
)
internal data class LorebookAttachmentEntity(
  val lorebookId: Uuid,
  val targetKind: String,
  val targetId: Uuid,
  val broughtByFile: Boolean,
  val pickedForCard: Boolean,
  val attachedAt: Long,
  val updatedAt: Long,
) {
  val target: AttachTarget
    get() = when (targetKind) {
      CHARACTER -> AttachTarget.Character(targetId)
      CHAT -> AttachTarget.Chat(targetId)
      PERSONA -> AttachTarget.Persona(targetId)
      else -> error("Unknown attachment target $targetKind")
    }

  companion object {
    private const val CHARACTER = "character"
    private const val CHAT = "chat"
    private const val PERSONA = "persona"

    fun attachedNow(lorebookId: Uuid, target: AttachTarget, now: Long) = LorebookAttachmentEntity(
      lorebookId = lorebookId,
      targetKind = when (target) {
        is AttachTarget.Character -> CHARACTER
        is AttachTarget.Chat -> CHAT
        is AttachTarget.Persona -> PERSONA
      },
      targetId = target.id,
      broughtByFile = false,
      pickedForCard = false,
      attachedAt = now,
      updatedAt = now,
    )
  }
}

@Entity(
  tableName = LOREBOOK_TIMED_STATES_TABLE,
  foreignKeys = [
    ForeignKey(entity = LorebookEntryEntity::class, parentColumns = ["id"], childColumns = ["entryId"]),
  ],
  indices = [Index("chatId", "entryId", "effect", unique = true), Index("entryId")],
)
@TypeConverters(LorebookConverters::class)
internal data class LorebookTimedStateEntity(
  @PrimaryKey val id: Uuid,
  val chatId: Uuid,
  val entryId: Uuid,
  val effect: TimedEffect,
  val start: Int,
  val end: Int,
  val protected: Boolean,
  val updatedAt: Long,
) {
  fun toState() = LorebookTimedState(entryId, effect, start, end, protected)
}

internal data class LorebookRows(
  @Embedded val lorebook: LorebookEntity,
  @Relation(parentColumn = "id", entityColumn = "lorebookId") val entries: List<LorebookEntryEntity>,
) {
  fun toLorebook() = Lorebook(
    id = lorebook.id,
    name = lorebook.name,
    global = lorebook.global,
    entries = entries.sortedBy { it.indexInBook }.map { LorebookEntry(it.id, it.fields) },
    extra = lorebook.extra,
  )
}

internal data class LorebookItemRow(val id: Uuid, val name: String, val global: Boolean, val entryCount: Int)

internal object LorebookConverters {
  @TypeConverter
  fun fieldsToText(fields: LorebookEntryFields): String = EveryFieldJson.encodeToString(fields)

  @TypeConverter
  fun textToFields(text: String): LorebookEntryFields = EveryFieldJson.decodeFromString(text)

  @TypeConverter
  fun extraToText(extra: JsonObject): String = EveryFieldJson.encodeToString(extra)

  @TypeConverter
  fun textToExtra(text: String): JsonObject = EveryFieldJson.decodeFromString(text)

  @TypeConverter
  fun effectToText(effect: TimedEffect): String = when (effect) {
    TimedEffect.Sticky -> "sticky"
    TimedEffect.Cooldown -> "cooldown"
  }

  @TypeConverter
  fun textToEffect(text: String): TimedEffect = when (text) {
    "sticky" -> TimedEffect.Sticky
    "cooldown" -> TimedEffect.Cooldown
    else -> error("Unknown timed effect $text")
  }
}
