package dev.marzahn.gloriana.logic.summary.storage

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import dev.marzahn.gloriana.logic.storage.BUMPED_UPDATED_AT
import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.storage.INSERT_TOMBSTONES
import dev.marzahn.gloriana.logic.storage.OR_RENEW_TOMBSTONES
import dev.marzahn.gloriana.logic.storage.UPDATED_AT_BUMPED_TO_NOW
import dev.marzahn.gloriana.logic.summary.MessageRange
import dev.marzahn.gloriana.logic.summary.Snippet
import dev.marzahn.gloriana.logic.summary.StaleCause
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

internal const val SNIPPETS_TABLE = "snippets"

internal val SnippetsEntityType = EntityType(SNIPPETS_TABLE)

private const val MARK_STALE = "staleCause = :cause, staleMarkedAt = $BUMPED_UPDATED_AT"

internal data class StaleMark(
  @ColumnInfo(name = "staleCause") val cause: StaleCause,
  @ColumnInfo(name = "staleMarkedAt") val markedAt: Long,
)

internal fun List<SnippetEntity>.lastCoveredPosition(): Long? =
  filter { it.layer == 0 }.maxOfOrNull { it.layer0Range().lastPosition }

@Entity(
  tableName = SNIPPETS_TABLE,
  indices = [
    Index("chatId", "layer", "position", unique = true),
    Index("chatId", "coveredBy"),
    Index("coveredBy"),
  ],
)
internal data class SnippetEntity(
  @PrimaryKey val id: Uuid,
  val chatId: Uuid,
  val layer: Int,
  val position: Long,
  val text: String,
  @Embedded val staleMark: StaleMark?,
  val edited: Boolean,
  val firstPosition: Long?,
  val lastPosition: Long?,
  val coveredBy: Uuid?,
  val updatedAt: Long,
) {
  fun layer0Range(): MessageRange {
    check(layer == 0) { "Only Layer 0 Snippets cover a message range" }
    return MessageRange(checkNotNull(firstPosition), checkNotNull(lastPosition))
  }

  fun toSnippet(): Snippet = Snippet(
    id = id,
    chatId = chatId,
    layer = layer,
    position = position,
    text = text,
    staleCause = staleMark?.cause,
    edited = edited,
    messageRange = if (layer == 0) layer0Range() else null,
    coveredBy = coveredBy,
  )
}

@Dao
internal interface SnippetDao {
  @Query("SELECT * FROM $SNIPPETS_TABLE WHERE id = :id")
  suspend fun find(id: Uuid): SnippetEntity?

  @Query("SELECT * FROM $SNIPPETS_TABLE WHERE id IN (:ids)")
  suspend fun findAll(ids: List<Uuid>): List<SnippetEntity>

  @Query("SELECT * FROM $SNIPPETS_TABLE WHERE chatId = :chatId ORDER BY layer ASC, position ASC")
  suspend fun all(chatId: Uuid): List<SnippetEntity>

  @Query("SELECT * FROM $SNIPPETS_TABLE WHERE chatId = :chatId ORDER BY layer ASC, position ASC")
  fun observeAll(chatId: Uuid): Flow<List<SnippetEntity>>

  @Query(
    "SELECT * FROM $SNIPPETS_TABLE WHERE chatId = :chatId AND coveredBy IS NULL " +
      "ORDER BY layer DESC, position ASC",
  )
  suspend fun summary(chatId: Uuid): List<SnippetEntity>

  @Query("SELECT * FROM $SNIPPETS_TABLE WHERE coveredBy = :snippetId ORDER BY position ASC")
  suspend fun sourcesOf(snippetId: Uuid): List<SnippetEntity>

  @Query(
    "SELECT * FROM $SNIPPETS_TABLE WHERE chatId = :chatId AND layer = 0 " +
      "AND firstPosition <= :maxPosition AND lastPosition >= :minPosition",
  )
  suspend fun layer0Overlapping(chatId: Uuid, minPosition: Long, maxPosition: Long): List<SnippetEntity>

  @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM $SNIPPETS_TABLE WHERE chatId = :chatId AND layer = :layer")
  suspend fun nextPosition(chatId: Uuid, layer: Int): Long

  @Insert
  suspend fun insert(snippet: SnippetEntity)

  @Insert
  suspend fun insertAll(snippets: List<SnippetEntity>)

  @Query("UPDATE $SNIPPETS_TABLE SET coveredBy = :coveredBy, $UPDATED_AT_BUMPED_TO_NOW WHERE id IN (:ids)")
  suspend fun setCoveredBy(ids: List<Uuid>, coveredBy: Uuid, now: Long)

  @Query("UPDATE $SNIPPETS_TABLE SET text = :text, edited = 1, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :id")
  suspend fun editText(id: Uuid, text: String, now: Long): Int

  @Query(
    "UPDATE $SNIPPETS_TABLE SET text = :text, staleCause = NULL, staleMarkedAt = NULL, " +
      "edited = 0, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :id",
  )
  suspend fun replaceRegenerated(id: Uuid, text: String, now: Long): Int

  @Query("UPDATE $SNIPPETS_TABLE SET $MARK_STALE, $UPDATED_AT_BUMPED_TO_NOW WHERE id IN (:ids)")
  suspend fun markStale(ids: List<Uuid>, cause: StaleCause, now: Long)

  @Query(
    "UPDATE $SNIPPETS_TABLE SET $MARK_STALE, lastPosition = :lastPosition, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :id",
  )
  suspend fun markStaleAndClamp(id: Uuid, lastPosition: Long, cause: StaleCause, now: Long)

  @Query(
    "UPDATE $SNIPPETS_TABLE SET staleCause = :cause, staleMarkedAt = :markedAt, " +
      "lastPosition = :lastPosition, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :id",
  )
  suspend fun restore(id: Uuid, cause: StaleCause?, markedAt: Long?, lastPosition: Long?, now: Long)

  @Query(
    "$INSERT_TOMBSTONES SELECT '$SNIPPETS_TABLE', id, :now, :now FROM $SNIPPETS_TABLE " +
      "WHERE id IN (:ids) $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstone(ids: List<Uuid>, now: Long)

  @Query("DELETE FROM $SNIPPETS_TABLE WHERE id IN (:ids)")
  suspend fun delete(ids: List<Uuid>)

  @Query(
    "$INSERT_TOMBSTONES SELECT '$SNIPPETS_TABLE', id, :now, :now FROM $SNIPPETS_TABLE " +
      "WHERE chatId = :chatId $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstoneOfChat(chatId: Uuid, now: Long)

  @Query("DELETE FROM $SNIPPETS_TABLE WHERE chatId = :chatId")
  suspend fun deleteOfChat(chatId: Uuid)
}
