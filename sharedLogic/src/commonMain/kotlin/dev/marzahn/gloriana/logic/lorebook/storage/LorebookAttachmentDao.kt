package dev.marzahn.gloriana.logic.lorebook.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import dev.marzahn.gloriana.logic.characters.storage.CHARACTERS_TABLE
import dev.marzahn.gloriana.logic.storage.INSERT_TOMBSTONES
import dev.marzahn.gloriana.logic.storage.OR_RENEW_TOMBSTONES
import dev.marzahn.gloriana.logic.storage.UPDATED_AT_BUMPED_TO_NOW
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private const val TOMBSTONE_ATTACHMENTS =
  "$INSERT_TOMBSTONES SELECT '$LOREBOOK_ATTACHMENTS_TABLE', CAST(lorebookId || targetId AS BLOB), :now, :now " +
    "FROM $LOREBOOK_ATTACHMENTS_TABLE"

internal const val CARD_OWNER_ALIAS = "cardOwner"

private const val CARD_LOREBOOK_NONE =
  "SELECT 1 FROM $CHARACTERS_TABLE c WHERE c.id = :characterId AND c.cardLorebookNone"

private const val CARD_OWNER_PICKED_NONE =
  "SELECT 1 FROM $CHARACTERS_TABLE c WHERE c.id = $CARD_OWNER_ALIAS.id AND c.cardLorebookNone"

internal const val CARD_LOREBOOK_OF_CARD_OWNER_ALIAS =
  "SELECT card.lorebookId FROM $LOREBOOK_ATTACHMENTS_TABLE card WHERE card.targetId = $CARD_OWNER_ALIAS.id " +
    "AND (card.pickedForCard OR card.broughtByFile) AND NOT EXISTS ($CARD_OWNER_PICKED_NONE) " +
    "ORDER BY card.pickedForCard DESC LIMIT 1"

private const val CARD_LOREBOOK =
  "SELECT ($CARD_LOREBOOK_OF_CARD_OWNER_ALIAS) FROM (SELECT :characterId AS id) $CARD_OWNER_ALIAS"

private const val CHARACTERS_WHOSE_CARD_LOREBOOK_IS =
  "UPDATE $CHARACTERS_TABLE SET cardLorebookNone = 1, $UPDATED_AT_BUMPED_TO_NOW " +
    "WHERE NOT cardLorebookNone AND id IN (SELECT a.targetId FROM $LOREBOOK_ATTACHMENTS_TABLE a " +
    "WHERE a.lorebookId = :lorebookId AND (a.pickedForCard OR (a.broughtByFile AND NOT EXISTS " +
    "(SELECT 1 FROM $LOREBOOK_ATTACHMENTS_TABLE p WHERE p.targetId = a.targetId AND p.pickedForCard))))"

internal data class AttachedLorebook(val id: Uuid, val name: String)

internal data class AttachmentLinkRow(val lorebookId: Uuid, val broughtByFile: Boolean, val pickedForCard: Boolean)

@Dao
internal interface LorebookAttachmentDao {
  @Query(
    "SELECT lorebookId, broughtByFile, pickedForCard FROM $LOREBOOK_ATTACHMENTS_TABLE WHERE targetId = :targetId",
  )
  fun observeLinks(targetId: Uuid): Flow<List<AttachmentLinkRow>>

  @Query("SELECT EXISTS($CARD_LOREBOOK_NONE)")
  fun observeCardLorebookNone(characterId: Uuid): Flow<Boolean>

  @Query(
    "UPDATE $LOREBOOK_ATTACHMENTS_TABLE SET pickedForCard = 0, $UPDATED_AT_BUMPED_TO_NOW " +
      "WHERE targetId = :characterId AND pickedForCard",
  )
  suspend fun clearPickedForCard(characterId: Uuid, now: Long)

  @Query(
    "UPDATE $CHARACTERS_TABLE SET cardLorebookNone = :none, $UPDATED_AT_BUMPED_TO_NOW " +
      "WHERE id = :characterId AND cardLorebookNone != :none",
  )
  suspend fun setCardLorebookNone(characterId: Uuid, none: Boolean, now: Long)

  @Query("$CHARACTERS_WHOSE_CARD_LOREBOOK_IS AND id = :characterId")
  suspend fun cardLorebookNoneIfItIs(lorebookId: Uuid, characterId: Uuid, now: Long)

  @Query(CHARACTERS_WHOSE_CARD_LOREBOOK_IS)
  suspend fun cardLorebookNoneWhereItIs(lorebookId: Uuid, now: Long)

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

  @Query("SELECT * FROM $LOREBOOK_ATTACHMENTS_TABLE WHERE targetId IN (:targetIds) ORDER BY attachedAt, rowid")
  suspend fun attachmentsInAttachOrder(targetIds: List<Uuid>): List<LorebookAttachmentEntity>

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
