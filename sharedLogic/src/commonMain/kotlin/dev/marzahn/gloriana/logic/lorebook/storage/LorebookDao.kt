package dev.marzahn.gloriana.logic.lorebook.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.Upsert
import dev.marzahn.gloriana.logic.storage.INSERT_TOMBSTONES
import dev.marzahn.gloriana.logic.storage.OR_RENEW_TOMBSTONES
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

internal const val LOREBOOK_ITEMS =
  "SELECT l.id, l.name, l.global, (SELECT COUNT(*) FROM $LOREBOOK_ENTRIES_TABLE e WHERE e.lorebookId = l.id) " +
    "AS entryCount FROM $LOREBOOKS_TABLE l"

@Dao
@TypeConverters(LorebookConverters::class)
internal interface LorebookDao {
  @Query("$LOREBOOK_ITEMS ORDER BY l.name")
  fun observeItems(): Flow<List<LorebookItemRow>>

  @Transaction
  @Query("SELECT * FROM $LOREBOOKS_TABLE WHERE id = :id")
  fun observe(id: Uuid): Flow<LorebookRows?>

  @Transaction
  @Query("SELECT * FROM $LOREBOOKS_TABLE WHERE id = :id")
  suspend fun rows(id: Uuid): LorebookRows?

  @Transaction
  @Query(
    "SELECT * FROM $LOREBOOKS_TABLE WHERE global OR id IN " +
      "(SELECT lorebookId FROM $LOREBOOK_ATTACHMENTS_TABLE WHERE targetId IN (:targetIds)) ORDER BY name, id",
  )
  suspend fun globalOrAttachedTo(targetIds: List<Uuid>): List<LorebookRows>

  @Query("SELECT * FROM $LOREBOOKS_TABLE WHERE id = :id")
  suspend fun find(id: Uuid): LorebookEntity?

  @Query("SELECT * FROM $LOREBOOK_ENTRIES_TABLE WHERE lorebookId = :lorebookId")
  suspend fun entriesOf(lorebookId: Uuid): List<LorebookEntryEntity>

  @Query(
    "SELECT * FROM $LOREBOOK_ENTRIES_TABLE WHERE EXISTS " +
      "(SELECT 1 FROM json_each(fields, '$.characterFilter.characterIds') WHERE value = :characterId)",
  )
  suspend fun entriesFilteringOn(characterId: String): List<LorebookEntryEntity>

  @Query("SELECT id FROM $LOREBOOK_ENTRIES_TABLE WHERE id IN (:entryIds) AND lorebookId != :lorebookId")
  suspend fun entryIdsOfOtherLorebooks(lorebookId: Uuid, entryIds: List<Uuid>): List<Uuid>

  @Insert
  suspend fun insert(lorebook: LorebookEntity)

  @Update
  suspend fun update(lorebook: LorebookEntity)

  @Upsert
  suspend fun upsertEntries(entries: List<LorebookEntryEntity>)

  @Query(
    "$INSERT_TOMBSTONES SELECT '$LOREBOOK_ENTRIES_TABLE', id, :now, :now FROM $LOREBOOK_ENTRIES_TABLE " +
      "WHERE id IN (:entryIds) $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstoneEntries(entryIds: List<Uuid>, now: Long)

  @Query("DELETE FROM $LOREBOOK_ENTRIES_TABLE WHERE id IN (:entryIds)")
  suspend fun deleteEntries(entryIds: List<Uuid>)

  @Query(
    "$INSERT_TOMBSTONES SELECT '$LOREBOOK_ENTRIES_TABLE', id, :now, :now FROM $LOREBOOK_ENTRIES_TABLE " +
      "WHERE lorebookId = :lorebookId $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstoneEntriesOf(lorebookId: Uuid, now: Long)

  @Query("DELETE FROM $LOREBOOK_ENTRIES_TABLE WHERE lorebookId = :lorebookId")
  suspend fun deleteEntriesOf(lorebookId: Uuid)

  @Query(
    "$INSERT_TOMBSTONES SELECT '$LOREBOOKS_TABLE', id, :now, :now FROM $LOREBOOKS_TABLE " +
      "WHERE id = :lorebookId $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstoneLorebook(lorebookId: Uuid, now: Long)

  @Query("DELETE FROM $LOREBOOKS_TABLE WHERE id = :lorebookId")
  suspend fun delete(lorebookId: Uuid): Int
}
