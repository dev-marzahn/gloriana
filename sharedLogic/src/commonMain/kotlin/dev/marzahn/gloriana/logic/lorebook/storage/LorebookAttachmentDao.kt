package dev.marzahn.gloriana.logic.lorebook.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import dev.marzahn.gloriana.logic.storage.INSERT_TOMBSTONES
import dev.marzahn.gloriana.logic.storage.OR_RENEW_TOMBSTONES
import dev.marzahn.gloriana.logic.storage.UPDATED_AT_BUMPED_TO_NOW
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private const val TOMBSTONE_ATTACHMENTS =
  "$INSERT_TOMBSTONES SELECT '$LOREBOOK_ATTACHMENTS_TABLE', CAST(lorebookId || targetId AS BLOB), :now, :now " +
    "FROM $LOREBOOK_ATTACHMENTS_TABLE"

internal const val CARD_OWNER_ALIAS = "cardOwner"

internal const val CARD_LOREBOOK_OF_CARD_OWNER_ALIAS =
  "SELECT card.lorebookId FROM $LOREBOOK_ATTACHMENTS_TABLE card WHERE card.targetId = $CARD_OWNER_ALIAS.id " +
    "AND (card.pickedForCard OR card.broughtByFile) ORDER BY card.pickedForCard DESC LIMIT 1"

private const val CARD_LOREBOOK =
  "SELECT ($CARD_LOREBOOK_OF_CARD_OWNER_ALIAS) FROM (SELECT :characterId AS id) $CARD_OWNER_ALIAS"

internal data class AttachedLorebook(val id: Uuid, val name: String)

@Dao
internal interface LorebookAttachmentDao {
  @Query(
    "$LOREBOOK_ITEMS JOIN $LOREBOOK_ATTACHMENTS_TABLE a ON a.lorebookId = l.id " +
      "WHERE a.targetId = :targetId ORDER BY l.name",
  )
  fun observeAttachedTo(targetId: Uuid): Flow<List<LorebookItemRow>>

  @Query(CARD_LOREBOOK)
  fun observeCardLorebook(characterId: Uuid): Flow<Uuid?>

  @Query(CARD_LOREBOOK)
  suspend fun cardLorebook(characterId: Uuid): Uuid?

  @Query(
    "SELECT l.id, l.name FROM $LOREBOOKS_TABLE l JOIN $LOREBOOK_ATTACHMENTS_TABLE a ON a.lorebookId = l.id " +
      "WHERE a.targetId = :targetId ORDER BY a.attachedAt DESC, a.rowid DESC",
  )
  suspend fun attachedNewestFirst(targetId: Uuid): List<AttachedLorebook>

  @Query("SELECT * FROM $LOREBOOK_ATTACHMENTS_TABLE WHERE lorebookId = :lorebookId AND targetId = :targetId")
  suspend fun attachment(lorebookId: Uuid, targetId: Uuid): LorebookAttachmentEntity?

  @Query("SELECT * FROM $LOREBOOK_ATTACHMENTS_TABLE WHERE targetId IN (:targetIds)")
  suspend fun attachmentsTo(targetIds: List<Uuid>): List<LorebookAttachmentEntity>

  @Insert
  suspend fun insert(attachment: LorebookAttachmentEntity)

  @Query("DELETE FROM $LOREBOOK_ATTACHMENTS_TABLE WHERE lorebookId = :lorebookId AND targetId = :targetId")
  suspend fun delete(lorebookId: Uuid, targetId: Uuid): Int

  @Query(
    "UPDATE $LOREBOOK_ATTACHMENTS_TABLE SET broughtByFile = (lorebookId = :lorebookId), $UPDATED_AT_BUMPED_TO_NOW " +
      "WHERE targetId = :characterId AND broughtByFile != (lorebookId = :lorebookId)",
  )
  suspend fun markBroughtByFile(lorebookId: Uuid, characterId: Uuid, now: Long)

  @Query(
    "UPDATE $LOREBOOK_ATTACHMENTS_TABLE SET pickedForCard = (lorebookId = :lorebookId), $UPDATED_AT_BUMPED_TO_NOW " +
      "WHERE targetId = :characterId AND pickedForCard != (lorebookId = :lorebookId)",
  )
  suspend fun markPickedForCard(lorebookId: Uuid, characterId: Uuid, now: Long)

  @Query("$TOMBSTONE_ATTACHMENTS WHERE lorebookId = :lorebookId $OR_RENEW_TOMBSTONES")
  suspend fun tombstoneAttachmentsOf(lorebookId: Uuid, now: Long)

  @Query("DELETE FROM $LOREBOOK_ATTACHMENTS_TABLE WHERE lorebookId = :lorebookId")
  suspend fun deleteAttachmentsOf(lorebookId: Uuid)

  @Query("$TOMBSTONE_ATTACHMENTS WHERE targetId = :targetId $OR_RENEW_TOMBSTONES")
  suspend fun tombstoneAttachmentsTo(targetId: Uuid, now: Long)

  @Query("DELETE FROM $LOREBOOK_ATTACHMENTS_TABLE WHERE targetId = :targetId")
  suspend fun deleteAttachmentsTo(targetId: Uuid)
}
