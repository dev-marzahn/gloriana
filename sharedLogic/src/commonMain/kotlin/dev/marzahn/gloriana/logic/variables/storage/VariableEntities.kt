package dev.marzahn.gloriana.logic.variables.storage

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import dev.marzahn.gloriana.logic.storage.EntityType
import dev.marzahn.gloriana.logic.storage.INSERT_TOMBSTONES
import dev.marzahn.gloriana.logic.storage.OR_RENEW_TOMBSTONES
import kotlin.uuid.Uuid

internal const val CHAT_VARIABLES_TABLE = "chat_variables"
internal const val GLOBAL_VARIABLES_TABLE = "global_variables"

internal val ChatVariablesEntityType = EntityType(CHAT_VARIABLES_TABLE)
internal val GlobalVariablesEntityType = EntityType(GLOBAL_VARIABLES_TABLE)

internal sealed interface VariableRow {
  val id: Uuid
  val name: String
  val value: String
  val updatedAt: Long
}

@Entity(tableName = CHAT_VARIABLES_TABLE, indices = [Index("chatId", "name", unique = true)])
internal data class ChatVariableEntity(
  @PrimaryKey override val id: Uuid,
  val chatId: Uuid,
  override val name: String,
  override val value: String,
  override val updatedAt: Long,
) : VariableRow

@Entity(tableName = GLOBAL_VARIABLES_TABLE, indices = [Index("name", unique = true)])
internal data class GlobalVariableEntity(
  @PrimaryKey override val id: Uuid,
  override val name: String,
  override val value: String,
  override val updatedAt: Long,
) : VariableRow

@Dao
internal interface VariableDao {
  @Query("SELECT * FROM $CHAT_VARIABLES_TABLE WHERE chatId = :chatId")
  suspend fun chat(chatId: Uuid): List<ChatVariableEntity>

  @Query("SELECT * FROM $GLOBAL_VARIABLES_TABLE")
  suspend fun global(): List<GlobalVariableEntity>

  @Upsert
  suspend fun upsertChat(variables: List<ChatVariableEntity>)

  @Upsert
  suspend fun upsertGlobal(variables: List<GlobalVariableEntity>)

  @Query("DELETE FROM $CHAT_VARIABLES_TABLE WHERE id IN (:ids)")
  suspend fun deleteChat(ids: List<Uuid>)

  @Query("DELETE FROM $GLOBAL_VARIABLES_TABLE WHERE id IN (:ids)")
  suspend fun deleteGlobal(ids: List<Uuid>)

  @Query(
    "$INSERT_TOMBSTONES SELECT '$CHAT_VARIABLES_TABLE', id, :now, :now FROM $CHAT_VARIABLES_TABLE " +
      "WHERE chatId = :chatId $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstoneChatVariablesOf(chatId: Uuid, now: Long)

  @Query("DELETE FROM $CHAT_VARIABLES_TABLE WHERE chatId = :chatId")
  suspend fun deleteChatVariablesOf(chatId: Uuid)
}
