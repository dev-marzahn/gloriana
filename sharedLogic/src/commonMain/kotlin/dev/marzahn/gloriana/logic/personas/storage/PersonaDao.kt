package dev.marzahn.gloriana.logic.personas.storage

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import dev.marzahn.gloriana.logic.search.storage.PERSONA_LAST_CHATTED_JOIN_SQL
import dev.marzahn.gloriana.logic.settings.LibraryRows
import dev.marzahn.gloriana.logic.storage.PlacedRow
import dev.marzahn.gloriana.logic.storage.SearchableItemTable
import dev.marzahn.gloriana.logic.storage.UPDATED_AT_BUMPED_TO_NOW
import dev.marzahn.gloriana.logic.storage.UUID_V7_ID_TIMESTAMP_PREFIX_SQL
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private const val PERSONA_IN_FOLDER = "(:folderId IS NULL AND folderId IS NULL OR folderId = :folderId)"
private const val PERSONA_IN_FOLDER_ALIASED = "(:folderId IS NULL AND p.folderId IS NULL OR p.folderId = :folderId)"

internal data class PersonaLastChattedRow(
  @Embedded val persona: PersonaEntity,
  val lastChattedAt: Long?,
)

@Dao
internal interface PersonaDao : LibraryRows, SearchableItemTable {
  @Query("SELECT * FROM $PERSONAS_TABLE ORDER BY position")
  fun observeAll(): Flow<List<PersonaEntity>>

  @Query("SELECT COUNT(*) FROM $PERSONAS_TABLE")
  fun observeCount(): Flow<Int>

  @Query("SELECT * FROM $PERSONAS_TABLE WHERE $PERSONA_IN_FOLDER ORDER BY position ASC, id ASC")
  fun observeInFolderByOrder(folderId: Uuid?): Flow<List<PersonaEntity>>

  @Query(
    "SELECT * FROM $PERSONAS_TABLE WHERE $PERSONA_IN_FOLDER " +
      "ORDER BY $UUID_V7_ID_TIMESTAMP_PREFIX_SQL DESC, nameSortKey ASC, name ASC, id ASC",
  )
  fun observeInFolderNewest(folderId: Uuid?): Flow<List<PersonaEntity>>

  @Query("SELECT * FROM $PERSONAS_TABLE WHERE $PERSONA_IN_FOLDER")
  fun observeInFolder(folderId: Uuid?): Flow<List<PersonaEntity>>

  @Query(
    "SELECT p.*, lc.lastChattedAt AS lastChattedAt FROM $PERSONAS_TABLE p " +
      "$PERSONA_LAST_CHATTED_JOIN_SQL " +
      "WHERE $PERSONA_IN_FOLDER_ALIASED",
  )
  fun observeInFolderWithLastChatted(folderId: Uuid?): Flow<List<PersonaLastChattedRow>>

  @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM $PERSONAS_TABLE")
  suspend fun nextPosition(): Long

  @Query("SELECT id, position, updatedAt FROM $PERSONAS_TABLE ORDER BY position")
  suspend fun placedRows(): List<PlacedRow>

  @Query("SELECT id, position, updatedAt FROM $PERSONAS_TABLE WHERE $PERSONA_IN_FOLDER ORDER BY position")
  suspend fun placedRowsInFolder(folderId: Uuid?): List<PlacedRow>

  @Query("UPDATE $PERSONAS_TABLE SET position = :position, updatedAt = :updatedAt WHERE id = :id")
  suspend fun place(id: Uuid, position: Long, updatedAt: Long)

  @Query("SELECT * FROM $PERSONAS_TABLE WHERE id = :id")
  fun observe(id: Uuid): Flow<PersonaEntity?>

  @Query("SELECT id FROM $PERSONAS_TABLE")
  override fun observeIds(): Flow<List<Uuid>>

  @Query("SELECT * FROM $PERSONAS_TABLE WHERE id = :id")
  suspend fun find(id: Uuid): PersonaEntity?

  @Query("SELECT EXISTS(SELECT 1 FROM $PERSONAS_TABLE WHERE id = :id)")
  override suspend fun exists(id: Uuid): Boolean

  @Query("SELECT name FROM $PERSONAS_TABLE WHERE id = :id")
  override suspend fun name(id: Uuid): String?

  @Insert
  suspend fun insert(persona: PersonaEntity)

  @Update
  suspend fun update(persona: PersonaEntity)

  @Query("DELETE FROM $PERSONAS_TABLE WHERE id = :id")
  suspend fun delete(id: Uuid): Int

  @Query("SELECT avatarHash FROM $PERSONAS_TABLE WHERE avatarHash IS NOT NULL")
  suspend fun storedAvatarHashes(): List<String>

  @Query("UPDATE $PERSONAS_TABLE SET folderId = :folderId, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :id")
  override suspend fun setFolder(id: Uuid, folderId: Uuid?, now: Long): Int

  @Query("UPDATE $PERSONAS_TABLE SET folderId = :toFolderId, $UPDATED_AT_BUMPED_TO_NOW WHERE folderId = :fromFolderId")
  override suspend fun moveFolderContents(fromFolderId: Uuid, toFolderId: Uuid?, now: Long)

  @Query("SELECT folderId FROM $PERSONAS_TABLE WHERE id = :id")
  override fun observeFolder(id: Uuid): Flow<Uuid?>

  @Query("UPDATE $PERSONAS_TABLE SET tagsText = :tagsText WHERE id = :id")
  override suspend fun setTagsText(id: Uuid, tagsText: String)

  @Query("SELECT favourite FROM $PERSONAS_TABLE WHERE id = :id")
  override suspend fun findFavourite(id: Uuid): Boolean?

  @Query("UPDATE $PERSONAS_TABLE SET favourite = :favourite, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :id")
  override suspend fun setFavourite(id: Uuid, favourite: Boolean, now: Long): Int

  @Query("SELECT favourite FROM $PERSONAS_TABLE WHERE id = :id")
  override fun observeFavourite(id: Uuid): Flow<Boolean?>

  @Query("SELECT id FROM $PERSONAS_TABLE WHERE favourite = 1")
  override fun observeFavouriteIds(): Flow<List<Uuid>>

  @Query("SELECT * FROM $PERSONAS_TABLE WHERE id IN (:ids)")
  suspend fun byIds(ids: List<Uuid>): List<PersonaEntity>
}
