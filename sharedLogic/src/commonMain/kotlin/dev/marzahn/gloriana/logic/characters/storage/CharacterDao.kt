package dev.marzahn.gloriana.logic.characters.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import dev.marzahn.gloriana.logic.storage.SearchableItemTable
import dev.marzahn.gloriana.logic.storage.UPDATED_AT_BUMPED_TO_NOW
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private const val SUMMARY_COLUMNS = "id, name, avatarHash, creator, characterVersion"

internal data class CharacterNameRow(val id: Uuid, val name: String)

@Dao
internal interface CharacterDao : SearchableItemTable {
  @Query("SELECT id, name FROM characters")
  suspend fun names(): List<CharacterNameRow>

  @Query("SELECT $SUMMARY_COLUMNS FROM characters ORDER BY importedAt DESC")
  fun summaries(): Flow<List<CharacterSummaryRow>>

  @Query("SELECT COUNT(*) FROM characters")
  fun observeCount(): Flow<Int>

  @Query(
    "SELECT $SUMMARY_COLUMNS FROM characters " +
      "WHERE (:folderId IS NULL AND folderId IS NULL OR folderId = :folderId) " +
      "ORDER BY importedAt DESC, id ASC",
  )
  fun folderSummariesNewest(folderId: Uuid?): Flow<List<CharacterSummaryRow>>

  @Query(
    "SELECT $SUMMARY_COLUMNS FROM characters " +
      "WHERE (:folderId IS NULL AND folderId IS NULL OR folderId = :folderId) " +
      "ORDER BY nameSortKey ASC, name ASC, id ASC",
  )
  fun folderSummariesByName(folderId: Uuid?): Flow<List<CharacterSummaryRow>>

  @Query(
    "SELECT c.id, c.name, c.avatarHash, c.creator, c.characterVersion, lc.lastChattedAt FROM characters c " +
      "LEFT JOIN (" +
      "SELECT cc.characterId AS itemId, MAX(s.updatedAt) AS lastChattedAt " +
      "FROM chat_characters cc " +
      "JOIN messages m ON m.chatId = cc.chatId AND m.hidden = 0 " +
      "JOIN swipes s ON s.messageId = m.id AND s.swipeIndex = m.shownSwipe " +
      "GROUP BY cc.characterId" +
      ") lc ON lc.itemId = c.id " +
      "WHERE (:folderId IS NULL AND c.folderId IS NULL OR c.folderId = :folderId) " +
      "ORDER BY (lc.lastChattedAt IS NULL) ASC, lc.lastChattedAt DESC, c.nameSortKey ASC, c.name ASC, c.id ASC",
  )
  fun folderSummariesByLastChatted(folderId: Uuid?): Flow<List<CharacterLastChattedSummaryRow>>

  @Transaction
  @Query("SELECT * FROM characters WHERE id = :id")
  fun observeRows(id: Uuid): Flow<CharacterRows?>

  @Transaction
  @Query("SELECT * FROM characters WHERE id = :id")
  suspend fun rows(id: Uuid): CharacterRows?

  @Query("SELECT EXISTS(SELECT 1 FROM characters WHERE id = :id)")
  override suspend fun exists(id: Uuid): Boolean

  @Query("UPDATE $CHARACTERS_TABLE SET folderId = :folderId, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :id")
  override suspend fun setFolder(id: Uuid, folderId: Uuid?, now: Long): Int

  @Query(
    "UPDATE $CHARACTERS_TABLE SET folderId = :toFolderId, $UPDATED_AT_BUMPED_TO_NOW " +
      "WHERE folderId = :fromFolderId",
  )
  override suspend fun moveFolderContents(fromFolderId: Uuid, toFolderId: Uuid?, now: Long)

  @Query("SELECT folderId FROM $CHARACTERS_TABLE WHERE id = :id")
  override fun observeFolder(id: Uuid): Flow<Uuid?>

  @Query("UPDATE $CHARACTERS_TABLE SET tagsText = :tagsText WHERE id = :id")
  override suspend fun setTagsText(id: Uuid, tagsText: String)

  @Query("SELECT favourite FROM $CHARACTERS_TABLE WHERE id = :id")
  override suspend fun findFavourite(id: Uuid): Boolean?

  @Query("UPDATE $CHARACTERS_TABLE SET favourite = :favourite, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :id")
  override suspend fun setFavourite(id: Uuid, favourite: Boolean, now: Long): Int

  @Query("SELECT favourite FROM $CHARACTERS_TABLE WHERE id = :id")
  override fun observeFavourite(id: Uuid): Flow<Boolean?>

  @Query("SELECT id FROM $CHARACTERS_TABLE WHERE favourite = 1")
  override fun observeFavouriteIds(): Flow<List<Uuid>>

  @Query(
    "SELECT $SUMMARY_COLUMNS FROM characters WHERE nameKey = :nameKey AND creatorKey = :creatorKey " +
      "ORDER BY importedAt DESC LIMIT 1",
  )
  suspend fun lastImportedMatch(nameKey: String, creatorKey: String): CharacterSummaryRow?

  @Query("SELECT id FROM characters WHERE cardJson LIKE '%\"character_book\"%'")
  suspend fun idsMaybeHoldingEmbeddedLorebook(): List<Uuid>

  @Query("SELECT MAX(importedAt) FROM characters")
  suspend fun latestImportedAt(): Long?

  @Query(
    "SELECT avatarHash FROM characters WHERE avatarHash IS NOT NULL " +
      "UNION SELECT hash FROM character_assets WHERE hash IS NOT NULL",
  )
  suspend fun storedHashes(): List<String>

  @Insert
  suspend fun insert(character: CharacterEntity)

  @Update
  suspend fun update(character: CharacterEntity)

  @Query("DELETE FROM characters WHERE id = :id")
  suspend fun delete(id: Uuid)
}

@Dao
internal interface CharacterChildDao {
  @Insert
  suspend fun insertGreetings(greetings: List<CharacterGreetingEntity>)

  @Insert
  suspend fun insertAssets(assets: List<CharacterAssetEntity>)

  @Query("DELETE FROM character_greetings WHERE characterId = :characterId")
  suspend fun deleteGreetings(characterId: Uuid)

  @Query("DELETE FROM character_assets WHERE characterId = :characterId")
  suspend fun deleteAssets(characterId: Uuid)
}
