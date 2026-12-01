package dev.marzahn.gloriana.logic.lorebook.storage

import androidx.room.Dao
import androidx.room.Query
import androidx.room.TypeConverters
import androidx.room.Upsert
import dev.marzahn.gloriana.logic.storage.INSERT_TOMBSTONES
import dev.marzahn.gloriana.logic.storage.OR_RENEW_TOMBSTONES
import kotlin.uuid.Uuid

private const val ENTRIES_OF_LOREBOOK = "SELECT id FROM $LOREBOOK_ENTRIES_TABLE WHERE lorebookId = :lorebookId"

private const val TOMBSTONE_TIMED_STATES =
  "$INSERT_TOMBSTONES SELECT '$LOREBOOK_TIMED_STATES_TABLE', id, :now, :now FROM $LOREBOOK_TIMED_STATES_TABLE"

@Dao
@TypeConverters(LorebookConverters::class)
internal interface LorebookTimedStateDao {
  @Query("SELECT * FROM $LOREBOOK_TIMED_STATES_TABLE WHERE chatId = :chatId")
  suspend fun of(chatId: Uuid): List<LorebookTimedStateEntity>

  @Query("SELECT id FROM $LOREBOOK_ENTRIES_TABLE WHERE id IN (:entryIds)")
  suspend fun storedEntryIds(entryIds: List<Uuid>): List<Uuid>

  @Upsert
  suspend fun upsert(states: List<LorebookTimedStateEntity>)

  @Query("$TOMBSTONE_TIMED_STATES WHERE id IN (:ids) $OR_RENEW_TOMBSTONES")
  suspend fun tombstone(ids: List<Uuid>, now: Long)

  @Query("DELETE FROM $LOREBOOK_TIMED_STATES_TABLE WHERE id IN (:ids)")
  suspend fun delete(ids: List<Uuid>)

  @Query("$TOMBSTONE_TIMED_STATES WHERE chatId = :chatId $OR_RENEW_TOMBSTONES")
  suspend fun tombstoneOfChat(chatId: Uuid, now: Long)

  @Query("DELETE FROM $LOREBOOK_TIMED_STATES_TABLE WHERE chatId = :chatId")
  suspend fun deleteOfChat(chatId: Uuid)

  @Query("$TOMBSTONE_TIMED_STATES WHERE entryId IN (:entryIds) $OR_RENEW_TOMBSTONES")
  suspend fun tombstoneOfEntries(entryIds: List<Uuid>, now: Long)

  @Query("DELETE FROM $LOREBOOK_TIMED_STATES_TABLE WHERE entryId IN (:entryIds)")
  suspend fun deleteOfEntries(entryIds: List<Uuid>)

  @Query("$TOMBSTONE_TIMED_STATES WHERE entryId IN ($ENTRIES_OF_LOREBOOK) $OR_RENEW_TOMBSTONES")
  suspend fun tombstoneOfLorebook(lorebookId: Uuid, now: Long)

  @Query("DELETE FROM $LOREBOOK_TIMED_STATES_TABLE WHERE entryId IN ($ENTRIES_OF_LOREBOOK)")
  suspend fun deleteOfLorebook(lorebookId: Uuid)
}
