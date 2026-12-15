package dev.marzahn.gloriana.logic.folders.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.RoomRawQuery
import androidx.room.Update
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.storage.FolderItemCountRow
import dev.marzahn.gloriana.logic.storage.UPDATED_AT_BUMPED_TO_NOW
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

@Dao
internal interface FolderDao {
  @Query("SELECT * FROM $FOLDERS_TABLE WHERE itemKind = :itemKind")
  fun observeAll(itemKind: LibraryItemKind): Flow<List<FolderEntity>>

  @Query("SELECT * FROM $FOLDERS_TABLE WHERE id = :id")
  fun observe(id: Uuid): Flow<FolderEntity?>

  @Query("SELECT * FROM $FOLDERS_TABLE WHERE id = :id")
  suspend fun find(id: Uuid): FolderEntity?

  @Query("SELECT * FROM $FOLDERS_TABLE WHERE itemKind = :itemKind")
  suspend fun allOfKind(itemKind: LibraryItemKind): List<FolderEntity>

  @RawQuery
  suspend fun folderItemCounts(query: RoomRawQuery): List<FolderItemCountRow>

  @RawQuery
  suspend fun countInFolder(query: RoomRawQuery): Int

  @Insert
  suspend fun insert(folder: FolderEntity)

  @Update
  suspend fun update(folder: FolderEntity)

  @Query("UPDATE $FOLDERS_TABLE SET parentId = :toParentId, $UPDATED_AT_BUMPED_TO_NOW WHERE parentId = :fromParentId")
  suspend fun reparentChildren(fromParentId: Uuid, toParentId: Uuid?, now: Long)

  @Query("DELETE FROM $FOLDERS_TABLE WHERE id = :id")
  suspend fun delete(id: Uuid)
}

internal suspend fun FolderDao.hasFolder(kind: LibraryItemKind, folderId: Uuid): Boolean =
  find(folderId)?.itemKind == kind
