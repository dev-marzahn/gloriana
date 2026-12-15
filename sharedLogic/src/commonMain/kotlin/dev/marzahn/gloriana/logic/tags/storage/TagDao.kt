package dev.marzahn.gloriana.logic.tags.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

internal data class TagCountRow(
  val id: Uuid,
  val name: String,
  val itemCount: Int,
)

@Dao
internal interface TagDao {
  @Query("SELECT * FROM $TAGS_TABLE ORDER BY nameKey")
  fun observeAll(): Flow<List<TagEntity>>

  @Query(
    "SELECT t.id, t.name, COUNT(it.itemId) AS itemCount FROM $TAGS_TABLE t " +
      "LEFT JOIN $ITEM_TAGS_TABLE it ON t.id = it.tagId " +
      "GROUP BY t.id, t.name ORDER BY t.nameKey",
  )
  fun observeAllWithCounts(): Flow<List<TagCountRow>>

  @Query(
    "SELECT t.id, t.name, COUNT(it.itemId) AS itemCount FROM $TAGS_TABLE t " +
      "INNER JOIN $ITEM_TAGS_TABLE it ON t.id = it.tagId " +
      "WHERE it.itemKind = :itemKind " +
      "GROUP BY t.id, t.name ORDER BY t.nameKey",
  )
  fun observeForKindWithCounts(itemKind: LibraryItemKind): Flow<List<TagCountRow>>

  @Query(
    "SELECT t.* FROM $TAGS_TABLE t INNER JOIN $ITEM_TAGS_TABLE it ON t.id = it.tagId " +
      "WHERE it.itemKind = :itemKind AND it.itemId = :itemId ORDER BY it.position, t.nameKey",
  )
  fun observeForItem(itemKind: LibraryItemKind, itemId: Uuid): Flow<List<TagEntity>>

  @Query(
    "SELECT t.* FROM $TAGS_TABLE t INNER JOIN $ITEM_TAGS_TABLE it ON t.id = it.tagId " +
      "WHERE it.itemKind = :itemKind AND it.itemId = :itemId ORDER BY it.position, t.nameKey",
  )
  suspend fun tagsForItem(itemKind: LibraryItemKind, itemId: Uuid): List<TagEntity>

  @Query(
    "SELECT t.name FROM $TAGS_TABLE t INNER JOIN $ITEM_TAGS_TABLE it ON t.id = it.tagId " +
      "WHERE it.itemKind = :itemKind AND it.itemId = :itemId ORDER BY it.position, t.nameKey",
  )
  suspend fun tagNamesForItem(itemKind: LibraryItemKind, itemId: Uuid): List<String>

  @Query("SELECT * FROM $TAGS_TABLE WHERE id = :id")
  suspend fun find(id: Uuid): TagEntity?

  @Query("SELECT * FROM $TAGS_TABLE WHERE nameKey = :nameKey")
  suspend fun findByNameKey(nameKey: String): TagEntity?

  @Query("SELECT id FROM $TAGS_TABLE WHERE id IN (:ids)")
  suspend fun existingIds(ids: List<Uuid>): List<Uuid>

  @Query("SELECT * FROM $ITEM_TAGS_TABLE WHERE tagId = :tagId")
  suspend fun itemTagsOfTag(tagId: Uuid): List<ItemTagEntity>

  @Query("SELECT * FROM $ITEM_TAGS_TABLE WHERE itemKind = :itemKind AND itemId = :itemId")
  suspend fun itemTagsOfItem(itemKind: LibraryItemKind, itemId: Uuid): List<ItemTagEntity>

  @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM $ITEM_TAGS_TABLE WHERE itemKind = :itemKind AND itemId = :itemId")
  suspend fun nextPosition(itemKind: LibraryItemKind, itemId: Uuid): Int

  @Query("SELECT EXISTS(SELECT 1 FROM $ITEM_TAGS_TABLE WHERE tagId = :tagId)")
  suspend fun hasAnyItem(tagId: Uuid): Boolean

  @Insert
  suspend fun insertTag(tag: TagEntity)

  @Update
  suspend fun updateTag(tag: TagEntity)

  @Query("DELETE FROM $TAGS_TABLE WHERE id = :id")
  suspend fun deleteTag(id: Uuid)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertItemTag(link: ItemTagEntity)

  @Query(
    "UPDATE $ITEM_TAGS_TABLE SET position = :position, updatedAt = :updatedAt " +
      "WHERE tagId = :tagId AND itemId = :itemId",
  )
  suspend fun updateItemTagPosition(tagId: Uuid, itemId: Uuid, position: Int, updatedAt: Long)

  @Query("DELETE FROM $ITEM_TAGS_TABLE WHERE tagId = :tagId AND itemId = :itemId")
  suspend fun deleteItemTag(tagId: Uuid, itemId: Uuid): Int

  @Query("DELETE FROM $ITEM_TAGS_TABLE WHERE tagId = :tagId")
  suspend fun deleteItemTagsOfTag(tagId: Uuid)

  @Query("DELETE FROM $ITEM_TAGS_TABLE WHERE itemKind = :itemKind AND itemId = :itemId")
  suspend fun deleteItemTagsOfItem(itemKind: LibraryItemKind, itemId: Uuid)
}
