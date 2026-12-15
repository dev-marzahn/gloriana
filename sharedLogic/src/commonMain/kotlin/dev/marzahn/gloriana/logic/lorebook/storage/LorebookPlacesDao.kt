package dev.marzahn.gloriana.logic.lorebook.storage

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import dev.marzahn.gloriana.logic.characters.storage.CHARACTERS_TABLE
import dev.marzahn.gloriana.logic.personas.storage.PERSONAS_TABLE
import dev.marzahn.gloriana.logic.search.storage.LOREBOOK_LAST_AT_SQL
import dev.marzahn.gloriana.logic.search.storage.LOREBOOK_LAST_CHATTED_JOIN_SQL
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private const val LOREBOOK_IN_FOLDER = "(:folderId IS NULL AND l.folderId IS NULL OR l.folderId = :folderId)"

private const val LOREBOOK_ITEMS_WITH_LAST_CHATTED =
  "SELECT l.id, l.name, l.global, " +
    "(SELECT COUNT(*) FROM $LOREBOOK_ENTRIES_TABLE e WHERE e.lorebookId = l.id) AS entryCount, " +
    "$LOREBOOK_LAST_AT_SQL AS lastChattedAt " +
    "FROM $LOREBOOKS_TABLE l"

internal data class LorebookLastChattedRow(
  @Embedded val item: LorebookItemRow,
  val lastChattedAt: Long?,
)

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

  @Query("SELECT COUNT(*) FROM $LOREBOOKS_TABLE")
  fun observeCount(): Flow<Int>

  @Query("$LOREBOOK_ITEMS WHERE $LOREBOOK_IN_FOLDER ORDER BY l.createdAt DESC, l.id ASC")
  fun observeInFolderNewest(folderId: Uuid?): Flow<List<LorebookItemRow>>

  @Query("$LOREBOOK_ITEMS WHERE $LOREBOOK_IN_FOLDER")
  fun observeInFolder(folderId: Uuid?): Flow<List<LorebookItemRow>>

  @Query("$LOREBOOK_ITEMS_WITH_LAST_CHATTED $LOREBOOK_LAST_CHATTED_JOIN_SQL WHERE $LOREBOOK_IN_FOLDER")
  fun observeInFolderWithLastChatted(folderId: Uuid?): Flow<List<LorebookLastChattedRow>>

  @Query("SELECT id FROM $LOREBOOKS_TABLE ORDER BY createdAt DESC")
  suspend fun idsNewestFirst(): List<Uuid>

  @Query("$PLACES ORDER BY a.attachedAt")
  fun observeAll(): Flow<List<LorebookPlaceRow>>

  @Query("$PLACES WHERE a.lorebookId = :lorebookId ORDER BY a.attachedAt")
  fun observeOf(lorebookId: Uuid): Flow<List<LorebookPlaceRow>>
}
