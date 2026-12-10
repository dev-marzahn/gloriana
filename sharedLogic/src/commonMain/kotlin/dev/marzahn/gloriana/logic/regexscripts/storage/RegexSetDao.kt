package dev.marzahn.gloriana.logic.regexscripts.storage

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.TypeConverters
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private const val SETS_FOR_CHAT_QUERY =
  "SELECT s.* FROM $REGEX_SETS_TABLE s " +
    "INNER JOIN $CHAT_REGEX_SETS_TABLE c ON c.setId = s.id " +
    "WHERE c.chatId = :chatId " +
    "ORDER BY c.attachedAt, c.rowid"

@Dao
@TypeConverters(RegexScriptConverters::class)
internal interface RegexSetDao {
  @Transaction
  @Query("SELECT * FROM $REGEX_SETS_TABLE ORDER BY position")
  fun observeAll(): Flow<List<RegexSetRows>>

  @Transaction
  @Query("SELECT * FROM $REGEX_SETS_TABLE ORDER BY position DESC")
  fun observeAllNewestFirst(): Flow<List<RegexSetRows>>

  @Query("SELECT id FROM $REGEX_SETS_TABLE ORDER BY position DESC")
  suspend fun idsNewestFirst(): List<Uuid>

  @Transaction
  @Query("SELECT * FROM $REGEX_SETS_TABLE ORDER BY position")
  suspend fun all(): List<RegexSetRows>

  @Transaction
  @Query("SELECT * FROM $REGEX_SETS_TABLE WHERE id = :id")
  fun observe(id: Uuid): Flow<RegexSetRows?>

  @Transaction
  @Query("SELECT * FROM $REGEX_SETS_TABLE WHERE id = :id")
  suspend fun find(id: Uuid): RegexSetRows?

  @Query("SELECT setId, COUNT(*) AS chatCount FROM $CHAT_REGEX_SETS_TABLE GROUP BY setId")
  fun observeChatCounts(): Flow<List<SetChatCount>>

  @Query("SELECT COUNT(*) FROM $CHAT_REGEX_SETS_TABLE WHERE setId = :setId")
  fun observeChatCount(setId: Uuid): Flow<Int>

  @Query("SELECT COUNT(*) FROM $CHAT_REGEX_SETS_TABLE WHERE setId = :setId")
  suspend fun chatCount(setId: Uuid): Int

  @Query("SELECT * FROM $REGEX_SETS_TABLE WHERE id = :id")
  suspend fun findSet(id: Uuid): RegexSetEntity?

  @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM $REGEX_SETS_TABLE")
  suspend fun nextPosition(): Long

  @Upsert
  suspend fun upsertSet(set: RegexSetEntity)

  @Query("DELETE FROM $REGEX_SETS_TABLE WHERE id = :id")
  suspend fun deleteSet(id: Uuid)

  @Query("SELECT * FROM $REGEX_SET_SCRIPTS_TABLE WHERE setId = :setId ORDER BY position")
  suspend fun scriptsOf(setId: Uuid): List<RegexScriptEntity>

  @Query("SELECT id FROM $REGEX_SET_SCRIPTS_TABLE WHERE setId != :setId AND id IN (:ids)")
  suspend fun scriptIdsOfOtherSets(setId: Uuid, ids: List<Uuid>): List<Uuid>

  @Upsert
  suspend fun upsertScripts(scripts: List<RegexScriptEntity>)

  @Query("DELETE FROM $REGEX_SET_SCRIPTS_TABLE WHERE id IN (:ids)")
  suspend fun deleteScripts(ids: List<Uuid>)

  @Query("DELETE FROM $REGEX_SET_SCRIPTS_TABLE WHERE setId = :setId")
  suspend fun deleteScriptsOf(setId: Uuid)

  @Transaction
  @Query(SETS_FOR_CHAT_QUERY)
  fun observeForChat(chatId: Uuid): Flow<List<RegexSetRows>>

  @Transaction
  @Query(SETS_FOR_CHAT_QUERY)
  suspend fun forChat(chatId: Uuid): List<RegexSetRows>

  @Query("SELECT * FROM $CHAT_REGEX_SETS_TABLE WHERE chatId = :chatId ORDER BY attachedAt, rowid")
  suspend fun attachmentsOfChat(chatId: Uuid): List<ChatRegexSetEntity>

  @Query("SELECT * FROM $CHAT_REGEX_SETS_TABLE WHERE setId = :setId")
  suspend fun attachmentsOfSet(setId: Uuid): List<ChatRegexSetEntity>

  @Upsert
  suspend fun upsertAttachment(attachment: ChatRegexSetEntity)

  @Query("DELETE FROM $CHAT_REGEX_SETS_TABLE WHERE chatId = :chatId AND setId = :setId")
  suspend fun deleteAttachment(chatId: Uuid, setId: Uuid)

  @Query("DELETE FROM $CHAT_REGEX_SETS_TABLE WHERE chatId = :chatId")
  suspend fun deleteAttachmentsOfChat(chatId: Uuid)

  @Query("DELETE FROM $CHAT_REGEX_SETS_TABLE WHERE setId = :setId")
  suspend fun deleteAttachmentsOfSet(setId: Uuid)
}
