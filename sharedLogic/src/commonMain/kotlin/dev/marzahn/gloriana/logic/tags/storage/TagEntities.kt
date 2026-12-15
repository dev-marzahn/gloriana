package dev.marzahn.gloriana.logic.tags.storage

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.tags.Tag
import kotlin.uuid.Uuid

internal const val TAGS_TABLE = "tags"
internal const val ITEM_TAGS_TABLE = "item_tags"

internal val TagsEntityType = EntityType(TAGS_TABLE)
internal val ItemTagsEntityType = EntityType(ITEM_TAGS_TABLE)

@Entity(
  tableName = TAGS_TABLE,
  indices = [Index("nameKey", unique = true)],
)
internal data class TagEntity(
  @PrimaryKey val id: Uuid,
  val name: String,
  val nameKey: String,
  val updatedAt: Long,
) {
  fun toTag() = Tag(id, name)
}

@Entity(
  tableName = ITEM_TAGS_TABLE,
  primaryKeys = ["tagId", "itemId"],
  foreignKeys = [ForeignKey(entity = TagEntity::class, parentColumns = ["id"], childColumns = ["tagId"])],
  indices = [Index("itemId"), Index("itemKind", "itemId")],
)
internal data class ItemTagEntity(
  val tagId: Uuid,
  val itemKind: LibraryItemKind,
  val itemId: Uuid,
  val position: Int,
  val updatedAt: Long,
)
