package dev.marzahn.gloriana.logic.presets.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import dev.marzahn.gloriana.logic.settings.LibraryRows
import dev.marzahn.gloriana.logic.storage.LibraryItemTable
import dev.marzahn.gloriana.logic.storage.PlacedRow
import dev.marzahn.gloriana.logic.storage.UPDATED_AT_BUMPED_TO_NOW
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

@Dao
internal interface PresetDao : LibraryRows, LibraryItemTable {
  @Query(
    "SELECT id, name, " +
      "(SELECT COUNT(*) FROM $PRESET_ENTRIES_TABLE WHERE presetId = p.id) AS entries, " +
      "(SELECT COUNT(*) FROM $PRESET_ENTRIES_TABLE WHERE presetId = p.id AND enabled) AS entriesOn " +
      "FROM $PRESETS_TABLE p ORDER BY position",
  )
  fun summaries(): Flow<List<PresetSummaryRow>>

  @Query(
    "SELECT id, name, " +
      "(SELECT COUNT(*) FROM $PRESET_ENTRIES_TABLE WHERE presetId = p.id) AS entries, " +
      "(SELECT COUNT(*) FROM $PRESET_ENTRIES_TABLE WHERE presetId = p.id AND enabled) AS entriesOn " +
      "FROM $PRESETS_TABLE p WHERE (:folderId IS NULL AND folderId IS NULL OR folderId = :folderId) ORDER BY position",
  )
  fun summariesInFolder(folderId: Uuid?): Flow<List<PresetSummaryRow>>

  @Query("SELECT COUNT(*) FROM $PRESETS_TABLE")
  fun observeCount(): Flow<Int>

  @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM $PRESETS_TABLE")
  suspend fun nextPosition(): Long

  @Query("SELECT id, position, updatedAt FROM $PRESETS_TABLE ORDER BY position")
  suspend fun placedRows(): List<PlacedRow>

  @Query("UPDATE $PRESETS_TABLE SET position = :position, updatedAt = :updatedAt WHERE id = :id")
  suspend fun place(id: Uuid, position: Long, updatedAt: Long)

  @Query("SELECT id FROM $PRESETS_TABLE")
  override fun observeIds(): Flow<List<Uuid>>

  @Query("SELECT EXISTS(SELECT 1 FROM $PRESETS_TABLE WHERE id = :id)")
  override suspend fun exists(id: Uuid): Boolean

  @Query("SELECT name FROM $PRESETS_TABLE WHERE id = :id")
  override suspend fun name(id: Uuid): String?

  @Transaction
  @Query("SELECT * FROM $PRESETS_TABLE WHERE id = :id")
  fun observeRows(id: Uuid): Flow<PresetRows?>

  @Transaction
  @Query("SELECT * FROM $PRESETS_TABLE WHERE id = :id")
  suspend fun rows(id: Uuid): PresetRows?

  @Insert
  suspend fun insert(preset: PresetEntity)

  @Update
  suspend fun update(preset: PresetEntity)

  @Query("DELETE FROM $PRESETS_TABLE WHERE id = :id")
  suspend fun delete(id: Uuid)

  @Query(
    "SELECT id FROM $PRESET_ENTRIES_TABLE WHERE id IN (:ids) AND presetId != :presetId " +
      "UNION SELECT id FROM $PRESET_GROUPS_TABLE WHERE id IN (:ids) AND presetId != :presetId",
  )
  suspend fun idsOfOtherPresets(presetId: Uuid, ids: List<Uuid>): List<Uuid>

  @Upsert
  suspend fun upsertEntries(entries: List<PresetEntryEntity>)

  @Upsert
  suspend fun upsertGroups(groups: List<PresetGroupEntity>)

  @Query("DELETE FROM $PRESET_ENTRIES_TABLE WHERE id IN (:ids)")
  suspend fun deleteEntries(ids: List<Uuid>)

  @Query("DELETE FROM $PRESET_GROUPS_TABLE WHERE id IN (:ids)")
  suspend fun deleteGroups(ids: List<Uuid>)

  @Query("UPDATE $PRESETS_TABLE SET folderId = :folderId, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :id")
  override suspend fun setFolder(id: Uuid, folderId: Uuid?, now: Long): Int

  @Query("UPDATE $PRESETS_TABLE SET folderId = :toFolderId, $UPDATED_AT_BUMPED_TO_NOW WHERE folderId = :fromFolderId")
  override suspend fun moveFolderContents(fromFolderId: Uuid, toFolderId: Uuid?, now: Long)

  @Query("SELECT folderId FROM $PRESETS_TABLE WHERE id = :id")
  override fun observeFolder(id: Uuid): Flow<Uuid?>
}
