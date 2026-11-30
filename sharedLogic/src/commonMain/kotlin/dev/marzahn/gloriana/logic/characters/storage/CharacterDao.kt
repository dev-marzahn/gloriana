package dev.marzahn.gloriana.logic.characters.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private const val SUMMARY_COLUMNS = "id, name, avatarHash, creator, characterVersion"

@Dao
internal interface CharacterDao {
  @Query("SELECT $SUMMARY_COLUMNS FROM characters ORDER BY importedAt DESC")
  fun summaries(): Flow<List<CharacterSummaryRow>>

  @Transaction
  @Query("SELECT * FROM characters WHERE id = :id")
  fun observeRows(id: Uuid): Flow<CharacterRows?>

  @Transaction
  @Query("SELECT * FROM characters WHERE id = :id")
  suspend fun rows(id: Uuid): CharacterRows?

  @Query(
    "SELECT $SUMMARY_COLUMNS FROM characters WHERE nameKey = :nameKey AND creatorKey = :creatorKey " +
      "ORDER BY importedAt DESC LIMIT 1",
  )
  suspend fun lastImportedMatch(nameKey: String, creatorKey: String): CharacterSummaryRow?

  @Query("SELECT MAX(importedAt) FROM characters")
  suspend fun latestImportedAt(): Long?

  @Query(
    "SELECT avatarHash FROM characters WHERE avatarHash IS NOT NULL " +
      "UNION SELECT hash FROM character_assets WHERE hash IS NOT NULL",
  )
  suspend fun storedHashes(): List<String>

  @Query("SELECT updatedAt FROM characters WHERE id = :id")
  suspend fun updatedAt(id: Uuid): Long?

  @Query(
    "UPDATE characters SET pronoun_subject = :subject, pronoun_objective = :objective, " +
      "pronoun_possessive = :possessive, pronoun_possessivePronoun = :possessivePronoun, " +
      "pronoun_reflexive = :reflexive, updatedAt = :updatedAt WHERE id = :id",
  )
  suspend fun updatePronouns(
    id: Uuid,
    subject: String?,
    objective: String?,
    possessive: String?,
    possessivePronoun: String?,
    reflexive: String?,
    updatedAt: Long,
  )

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
