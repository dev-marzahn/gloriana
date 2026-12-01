package dev.marzahn.gloriana.logic.lorebook.storage

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import dev.marzahn.gloriana.logic.characters.storage.CHARACTERS_TABLE
import dev.marzahn.gloriana.logic.personas.storage.PERSONAS_TABLE
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private const val EXPORTS_WITH_IT = "COALESCE(a.lorebookId = ($CARD_LOREBOOK_OF_CARD_OWNER_ALIAS), 0)"

private const val PLACES =
  "SELECT a.*, COALESCE($CARD_OWNER_ALIAS.name, p.name) AS name, $EXPORTS_WITH_IT AS exportsWithIt " +
    "FROM $LOREBOOK_ATTACHMENTS_TABLE a " +
    "LEFT JOIN $CHARACTERS_TABLE $CARD_OWNER_ALIAS ON $CARD_OWNER_ALIAS.id = a.targetId " +
    "LEFT JOIN $PERSONAS_TABLE p ON p.id = a.targetId"

internal data class LorebookPlaceRow(
  @Embedded val attachment: LorebookAttachmentEntity,
  val name: String?,
  val exportsWithIt: Boolean,
)

@Dao
internal interface LorebookPlacesDao {
  @Query("$LOREBOOK_ITEMS ORDER BY l.createdAt DESC")
  fun observeNewestFirst(): Flow<List<LorebookItemRow>>

  @Query("SELECT id FROM $LOREBOOKS_TABLE ORDER BY createdAt DESC")
  suspend fun idsNewestFirst(): List<Uuid>

  @Query("$PLACES ORDER BY a.attachedAt")
  fun observeAll(): Flow<List<LorebookPlaceRow>>

  @Query("$PLACES WHERE a.lorebookId = :lorebookId ORDER BY a.attachedAt")
  fun observeOf(lorebookId: Uuid): Flow<List<LorebookPlaceRow>>
}
