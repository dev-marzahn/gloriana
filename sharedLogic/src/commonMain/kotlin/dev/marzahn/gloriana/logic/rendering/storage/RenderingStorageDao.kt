package dev.marzahn.gloriana.logic.rendering.storage

import androidx.room.Dao
import androidx.room.Query
import androidx.room.TypeConverters
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

@Dao
@TypeConverters(RenderingStorageConverters::class)
internal interface RenderingStorageDao {
  @Query("SELECT * FROM $CHAT_TIER_OVERRIDES_TABLE WHERE chatId = :chatId")
  fun observeChatTierOverride(chatId: Uuid): Flow<ChatTierOverrideEntity?>

  @Query("SELECT * FROM $CHAT_TIER_OVERRIDES_TABLE WHERE chatId = :chatId")
  suspend fun findChatTierOverride(chatId: Uuid): ChatTierOverrideEntity?

  @Upsert
  suspend fun upsertChatTierOverride(override: ChatTierOverrideEntity)

  @Query("DELETE FROM $CHAT_TIER_OVERRIDES_TABLE WHERE id = :id")
  suspend fun deleteChatTierOverride(id: Uuid)

  @Query("SELECT * FROM $MESSAGE_TIER_OVERRIDES_TABLE WHERE chatId = :chatId")
  fun observeMessageTierOverrides(chatId: Uuid): Flow<List<MessageTierOverrideEntity>>

  @Query("SELECT * FROM $MESSAGE_TIER_OVERRIDES_TABLE WHERE chatId = :chatId")
  suspend fun messageTierOverridesOfChat(chatId: Uuid): List<MessageTierOverrideEntity>

  @Query("SELECT * FROM $MESSAGE_TIER_OVERRIDES_TABLE WHERE messageId = :messageId")
  suspend fun findMessageTierOverride(messageId: Uuid): MessageTierOverrideEntity?

  @Query("SELECT * FROM $MESSAGE_TIER_OVERRIDES_TABLE WHERE messageId IN (:messageIds)")
  suspend fun messageTierOverridesForMessages(messageIds: List<Uuid>): List<MessageTierOverrideEntity>

  @Upsert
  suspend fun upsertMessageTierOverride(override: MessageTierOverrideEntity)

  @Upsert
  suspend fun upsertMessageTierOverrides(overrides: List<MessageTierOverrideEntity>)

  @Query("DELETE FROM $MESSAGE_TIER_OVERRIDES_TABLE WHERE id = :id")
  suspend fun deleteMessageTierOverride(id: Uuid)

  @Query("DELETE FROM $MESSAGE_TIER_OVERRIDES_TABLE WHERE id IN (:ids)")
  suspend fun deleteMessageTierOverrides(ids: List<Uuid>)

  @Query("SELECT * FROM $CHAT_SCRIPTS_ALLOWED_TABLE WHERE chatId = :chatId")
  fun observeChatScriptsAllowed(chatId: Uuid): Flow<ChatScriptsAllowedEntity?>

  @Query("SELECT * FROM $CHAT_SCRIPTS_ALLOWED_TABLE WHERE chatId = :chatId")
  suspend fun findChatScriptsAllowed(chatId: Uuid): ChatScriptsAllowedEntity?

  @Upsert
  suspend fun upsertChatScriptsAllowed(entry: ChatScriptsAllowedEntity)

  @Query("DELETE FROM $CHAT_SCRIPTS_ALLOWED_TABLE WHERE id = :id")
  suspend fun deleteChatScriptsAllowed(id: Uuid)

  @Query("SELECT * FROM $CHAT_BLOCK_STATES_TABLE WHERE chatId = :chatId")
  fun observeBlockStates(chatId: Uuid): Flow<List<ChatBlockStateEntity>>

  @Query("SELECT * FROM $CHAT_BLOCK_STATES_TABLE WHERE chatId = :chatId")
  suspend fun blockStatesOfChat(chatId: Uuid): List<ChatBlockStateEntity>

  @Query("SELECT * FROM $CHAT_BLOCK_STATES_TABLE WHERE chatId = :chatId AND kind = :kind AND summary = :summary")
  suspend fun findBlockState(chatId: Uuid, kind: StoredBlockKind, summary: String): ChatBlockStateEntity?

  @Upsert
  suspend fun upsertBlockState(state: ChatBlockStateEntity)

  @Upsert
  suspend fun upsertBlockStates(states: List<ChatBlockStateEntity>)

  @Query("DELETE FROM $CHAT_BLOCK_STATES_TABLE WHERE chatId = :chatId")
  suspend fun deleteBlockStatesOfChat(chatId: Uuid)
}
