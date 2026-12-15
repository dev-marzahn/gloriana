package dev.marzahn.gloriana.logic.chat.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.Upsert
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.storage.CoveredMessageSnapshot
import dev.marzahn.gloriana.logic.storage.INSERT_TOMBSTONES
import dev.marzahn.gloriana.logic.storage.OR_RENEW_TOMBSTONES
import dev.marzahn.gloriana.logic.storage.UPDATED_AT_BUMPED_TO_NOW
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

private const val MESSAGES_OF_CHAT = "SELECT id FROM $MESSAGES_TABLE WHERE chatId = :chatId"

private const val TOMBSTONE_CHAT_CHARACTERS_WHERE =
  "$INSERT_TOMBSTONES SELECT '$CHAT_CHARACTERS_TABLE', CAST(chatId || characterId AS BLOB), :now, :now " +
    "FROM $CHAT_CHARACTERS_TABLE WHERE"

private const val SHOWN_MESSAGES_M2 =
  "FROM $MESSAGES_TABLE m2 JOIN $SWIPES_TABLE s2 ON s2.messageId = m2.id AND s2.swipeIndex = m2.shownSwipe " +
    "WHERE m2.hidden = 0"

private const val SETTLED_TEXT_M2 = "trim(s2.text, char(9, 10, 11, 12, 13, 32)) <> '' " +
  "AND NOT EXISTS (SELECT 1 FROM $SWIPE_DRAFTS_TABLE d WHERE d.messageId = m2.id)"

private const val LATEST_SHOWN_OF_C = "SELECT MAX(m2.position) $SHOWN_MESSAGES_M2 AND m2.chatId = c.id"

private const val SHOWN_MESSAGES_QUERY =
  "SELECT m.*, s.id AS shown_id, s.text AS shown_text, s.reasoning AS shown_reasoning, s.state AS shown_state, " +
    "s.failedLogId AS shown_failedLogId, " +
    "(SELECT COUNT(*) FROM $SWIPES_TABLE c WHERE c.messageId = m.id) AS swipeCount, " +
    "l.id AS failedNew_swipeId, l.failedLogId AS failedNew_logId " +
    "FROM $MESSAGES_TABLE m JOIN $SWIPES_TABLE s ON s.messageId = m.id AND s.swipeIndex = m.shownSwipe " +
    "LEFT JOIN $SWIPES_TABLE l ON l.messageId = m.id AND l.state = 'failed' AND l.swipeIndex != m.shownSwipe " +
    "AND l.superseded = 0 " +
    "AND l.swipeIndex = (SELECT MAX(latest.swipeIndex) FROM $SWIPES_TABLE latest WHERE latest.messageId = m.id) " +
    "WHERE m.chatId = :chatId ORDER BY m.position"

@Dao
internal interface ChatDao {
  @Transaction
  @Query("SELECT * FROM $CHATS_TABLE WHERE id = :id")
  fun observeRows(id: Uuid): Flow<ChatRows?>

  @Query(
    "SELECT c.id, c.title, c.connectionId, " +
      "(SELECT cc.characterId FROM $CHAT_CHARACTERS_TABLE cc WHERE cc.chatId = c.id " +
      "ORDER BY cc.position LIMIT 1) AS characterId, " +
      "s.state AS latest_state, s.updatedAt AS latest_at, " +
      "tm.role AS text_role, ts.text AS text_text, tm.position AS text_position " +
      "FROM $CHATS_TABLE c " +
      "LEFT JOIN $MESSAGES_TABLE m ON m.chatId = c.id AND m.position = ($LATEST_SHOWN_OF_C) " +
      "LEFT JOIN $SWIPES_TABLE s ON s.messageId = m.id AND s.swipeIndex = m.shownSwipe " +
      "LEFT JOIN $MESSAGES_TABLE tm ON tm.chatId = c.id AND tm.position = ($LATEST_SHOWN_OF_C AND $SETTLED_TEXT_M2) " +
      "LEFT JOIN $SWIPES_TABLE ts ON ts.messageId = tm.id AND ts.swipeIndex = tm.shownSwipe",
  )
  fun observeList(): Flow<List<ChatListRow>>

  @Query(
    "SELECT m2.role, s2.text, m2.position $SHOWN_MESSAGES_M2 AND m2.chatId = :chatId " +
      "AND $SETTLED_TEXT_M2 AND m2.position < :position ORDER BY m2.position DESC LIMIT 1",
  )
  suspend fun textBefore(chatId: Uuid, position: Long): LatestTextColumns?

  @Query("UPDATE $CHATS_TABLE SET personaId = :personaId, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :chatId")
  suspend fun setPersona(chatId: Uuid, personaId: Uuid, now: Long): Int

  @Query("UPDATE $CHATS_TABLE SET presetId = :presetId, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :chatId")
  suspend fun setPreset(chatId: Uuid, presetId: Uuid, now: Long): Int

  @Query("UPDATE $CHATS_TABLE SET connectionId = :connectionId, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :chatId")
  suspend fun setConnection(chatId: Uuid, connectionId: Uuid, now: Long): Int

  @Query("UPDATE $CHATS_TABLE SET title = :title, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :chatId")
  suspend fun setTitle(chatId: Uuid, title: String, now: Long): Int

  @Query(SHOWN_MESSAGES_QUERY)
  fun observeShownMessages(chatId: Uuid): Flow<List<ShownMessageRow>>

  @Query(SHOWN_MESSAGES_QUERY)
  suspend fun shownMessages(chatId: Uuid): List<ShownMessageRow>

  @Transaction
  @Query("SELECT * FROM $CHATS_TABLE WHERE id = :id")
  suspend fun rows(id: Uuid): ChatRows?

  @Transaction
  @Query("SELECT * FROM $MESSAGES_TABLE WHERE chatId = :chatId ORDER BY position")
  suspend fun messagesWithSwipes(chatId: Uuid): List<MessageWithSwipes>

  @Query(
    "SELECT m.id, m.position, m.hidden, s.swipeIndex, s.text " +
      "FROM $MESSAGES_TABLE m JOIN $SWIPES_TABLE s ON s.messageId = m.id AND s.swipeIndex = m.shownSwipe " +
      "WHERE m.chatId = :chatId AND m.position BETWEEN :firstPosition AND :lastPosition ORDER BY m.position",
  )
  suspend fun coveredMessagesInRange(
    chatId: Uuid,
    firstPosition: Long,
    lastPosition: Long,
  ): List<CoveredMessageSnapshot>

  @Query("SELECT EXISTS(SELECT 1 FROM $CHATS_TABLE WHERE id = :chatId)")
  suspend fun exists(chatId: Uuid): Boolean

  @Query("SELECT id FROM $CHATS_TABLE")
  suspend fun ids(): List<Uuid>

  @Query("SELECT * FROM $MESSAGES_TABLE WHERE chatId = :chatId ORDER BY position DESC LIMIT 1")
  suspend fun lastMessage(chatId: Uuid): MessageEntity?

  @Query("SELECT * FROM $MESSAGES_TABLE WHERE chatId = :chatId AND position < :position ORDER BY position DESC LIMIT 1")
  suspend fun lastMessageBefore(chatId: Uuid, position: Long): MessageEntity?

  @TypeConverters(ChatConverters::class)
  @Query("SELECT chatId, position, shownSwipe, role, hidden FROM $MESSAGES_TABLE WHERE id = :id")
  suspend fun messagePosition(id: Uuid): MessagePositionRow?

  @Query(
    "SELECT COUNT(*) FROM $MESSAGES_TABLE WHERE chatId = :chatId AND hidden = 0 AND position > :position",
  )
  suspend fun visibleMessagesAfter(chatId: Uuid, position: Long): Int

  @Query("SELECT position FROM $MESSAGES_TABLE WHERE id IN (:ids)")
  suspend fun positionsOf(ids: List<Uuid>): List<Long>

  @Query("SELECT position FROM $MESSAGES_TABLE WHERE id IN (:ids) AND hidden = :hidden")
  suspend fun positionsWithHidden(ids: List<Uuid>, hidden: Boolean): List<Long>

  @TypeConverters(ChatConverters::class)
  @Query(
    "SELECT EXISTS(SELECT 1 FROM $MESSAGES_TABLE WHERE chatId = :chatId AND role = :role AND position < :position)",
  )
  suspend fun hasEarlier(chatId: Uuid, role: MessageRole, position: Long): Boolean

  @Insert
  suspend fun insert(chat: ChatEntity)

  @Insert
  suspend fun insert(character: ChatCharacterEntity)

  @Insert
  suspend fun insert(message: MessageEntity)

  @Insert
  suspend fun insert(swipe: SwipeEntity)

  @Query("SELECT COUNT(*) FROM $MESSAGES_TABLE WHERE chatId = :chatId AND id IN (:ids)")
  suspend fun countOfChat(chatId: Uuid, ids: List<Uuid>): Int

  @Query(
    "UPDATE $SWIPES_TABLE SET text = :text, $UPDATED_AT_BUMPED_TO_NOW WHERE messageId = :messageId " +
      "AND swipeIndex = (SELECT shownSwipe FROM $MESSAGES_TABLE WHERE id = :messageId)",
  )
  suspend fun setShownText(messageId: Uuid, text: String, now: Long): Int

  @Query(
    "UPDATE $MESSAGES_TABLE SET shownSwipe = :swipeIndex, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :messageId " +
      "AND EXISTS(SELECT 1 FROM $SWIPES_TABLE WHERE messageId = :messageId AND swipeIndex = :swipeIndex)",
  )
  suspend fun showSwipe(messageId: Uuid, swipeIndex: Int, now: Long): Int

  @Query("UPDATE $MESSAGES_TABLE SET hidden = :hidden, $UPDATED_AT_BUMPED_TO_NOW WHERE id IN (:ids)")
  suspend fun setHidden(ids: List<Uuid>, hidden: Boolean, now: Long)

  @Transaction
  @Query(
    "SELECT later.* FROM $MESSAGES_TABLE recalled JOIN $MESSAGES_TABLE later " +
      "ON later.chatId = recalled.chatId AND later.position >= recalled.position " +
      "WHERE recalled.id = :messageId ORDER BY later.position",
  )
  suspend fun messageAndLater(messageId: Uuid): List<MessageWithSwipes>

  @Query("SELECT EXISTS(SELECT 1 FROM $SWIPE_DRAFTS_TABLE WHERE messageId IN (:ids))")
  suspend fun anyBeingWritten(ids: List<Uuid>): Boolean

  @Query("SELECT characterId FROM $CHAT_CHARACTERS_TABLE WHERE chatId = :chatId")
  suspend fun charactersOf(chatId: Uuid): List<Uuid>

  @Query(
    "$INSERT_TOMBSTONES SELECT '$SWIPES_TABLE', id, :now, :now FROM $SWIPES_TABLE " +
      "WHERE messageId IN (:ids) $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstoneSwipesOf(ids: List<Uuid>, now: Long)

  @Query(
    "$INSERT_TOMBSTONES SELECT '$MESSAGES_TABLE', id, :now, :now FROM $MESSAGES_TABLE " +
      "WHERE id IN (:ids) $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstone(ids: List<Uuid>, now: Long)

  @Query("DELETE FROM $SWIPE_DRAFTS_TABLE WHERE messageId IN (:ids)")
  suspend fun deleteDraftsOf(ids: List<Uuid>)

  @Query("DELETE FROM $SWIPES_TABLE WHERE messageId IN (:ids)")
  suspend fun deleteSwipesOf(ids: List<Uuid>)

  @Query("DELETE FROM $MESSAGES_TABLE WHERE id IN (:ids)")
  suspend fun delete(ids: List<Uuid>)

  @Insert
  suspend fun insertMessages(messages: List<MessageEntity>)

  @Insert
  suspend fun insertSwipes(swipes: List<SwipeEntity>)
}

@Dao
internal interface ChatReferenceDao {
  @Query("SELECT COUNT(*) FROM $CHATS_TABLE WHERE personaId = :id")
  suspend fun countUsingPersona(id: Uuid): Int

  @Query("SELECT COUNT(*) FROM $CHATS_TABLE WHERE presetId = :id")
  suspend fun countUsingPreset(id: Uuid): Int

  @Query("SELECT COUNT(*) FROM $CHATS_TABLE WHERE connectionId = :id")
  suspend fun countUsingConnection(id: Uuid): Int

  @Query("UPDATE $CHATS_TABLE SET personaId = :to, $UPDATED_AT_BUMPED_TO_NOW WHERE personaId = :from")
  suspend fun movePersona(from: Uuid, to: Uuid, now: Long)

  @Query("UPDATE $CHATS_TABLE SET presetId = :to, $UPDATED_AT_BUMPED_TO_NOW WHERE presetId = :from")
  suspend fun movePreset(from: Uuid, to: Uuid, now: Long)

  @Query("UPDATE $CHATS_TABLE SET connectionId = :to, $UPDATED_AT_BUMPED_TO_NOW WHERE connectionId = :from")
  suspend fun moveConnection(from: Uuid, to: Uuid?, now: Long)

  @Query("SELECT DISTINCT chatId FROM $CHAT_CHARACTERS_TABLE WHERE characterId = :characterId")
  suspend fun chatsWithCharacter(characterId: Uuid): List<Uuid>

  @Query("$TOMBSTONE_CHAT_CHARACTERS_WHERE characterId = :characterId $OR_RENEW_TOMBSTONES")
  suspend fun tombstonePlacesOf(characterId: Uuid, now: Long)

  @Query(
    "UPDATE $CHATS_TABLE SET $UPDATED_AT_BUMPED_TO_NOW WHERE id IN " +
      "(SELECT chatId FROM $CHAT_CHARACTERS_TABLE WHERE characterId = :characterId)",
  )
  suspend fun touchChatsWith(characterId: Uuid, now: Long)

  @Query("DELETE FROM $CHAT_CHARACTERS_TABLE WHERE characterId = :characterId")
  suspend fun removeFromChats(characterId: Uuid)

  @Query(
    "UPDATE $MESSAGES_TABLE SET speakingCharacterId = NULL, $UPDATED_AT_BUMPED_TO_NOW " +
      "WHERE speakingCharacterId = :characterId",
  )
  suspend fun clearSpeaker(characterId: Uuid, now: Long)
}

@Dao
internal interface ChatRemovalDao {
  @Query(
    "$INSERT_TOMBSTONES SELECT '$SWIPES_TABLE', id, :now, :now FROM $SWIPES_TABLE " +
      "WHERE messageId IN ($MESSAGES_OF_CHAT) $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstoneSwipesOf(chatId: Uuid, now: Long)

  @Query(
    "$INSERT_TOMBSTONES SELECT '$MESSAGES_TABLE', id, :now, :now FROM $MESSAGES_TABLE " +
      "WHERE chatId = :chatId $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstoneMessagesOf(chatId: Uuid, now: Long)

  @Query("$TOMBSTONE_CHAT_CHARACTERS_WHERE chatId = :chatId $OR_RENEW_TOMBSTONES")
  suspend fun tombstoneCharactersOf(chatId: Uuid, now: Long)

  @Query(
    "$INSERT_TOMBSTONES SELECT '$CHATS_TABLE', id, :now, :now FROM $CHATS_TABLE " +
      "WHERE id = :chatId $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstoneChat(chatId: Uuid, now: Long)

  @Query("DELETE FROM $SWIPE_DRAFTS_TABLE WHERE messageId IN ($MESSAGES_OF_CHAT)")
  suspend fun deleteDraftsOf(chatId: Uuid)

  @Query("DELETE FROM $SWIPES_TABLE WHERE messageId IN ($MESSAGES_OF_CHAT)")
  suspend fun deleteSwipesOf(chatId: Uuid)

  @Query("DELETE FROM $MESSAGES_TABLE WHERE chatId = :chatId")
  suspend fun deleteMessagesOf(chatId: Uuid)

  @Query("DELETE FROM $CHAT_CHARACTERS_TABLE WHERE chatId = :chatId")
  suspend fun deleteCharactersOf(chatId: Uuid)

  @Query("DELETE FROM $CHATS_TABLE WHERE id = :chatId")
  suspend fun delete(chatId: Uuid)
}

@Dao
internal interface SwipeDraftDao {
  @Query("SELECT * FROM $SWIPE_DRAFTS_TABLE")
  suspend fun all(): List<SwipeDraftEntity>

  @Query("SELECT * FROM $SWIPE_DRAFTS_TABLE WHERE messageId = :messageId")
  suspend fun forMessage(messageId: Uuid): SwipeDraftEntity?

  @Query(
    "SELECT d.messageId FROM $SWIPE_DRAFTS_TABLE d " +
      "JOIN $MESSAGES_TABLE m ON m.id = d.messageId WHERE m.chatId = :chatId",
  )
  suspend fun messageIdsOfChat(chatId: Uuid): List<Uuid>

  @Query("SELECT MAX(swipeIndex) FROM $SWIPES_TABLE WHERE messageId = :messageId")
  suspend fun lastSwipeIndex(messageId: Uuid): Int?

  @Query("SELECT * FROM $SWIPES_TABLE WHERE messageId = :messageId AND swipeIndex = :swipeIndex")
  suspend fun swipe(messageId: Uuid, swipeIndex: Int): SwipeEntity?

  @Update
  suspend fun update(swipe: SwipeEntity)

  @Query(
    "UPDATE $SWIPES_TABLE SET superseded = 1, $UPDATED_AT_BUMPED_TO_NOW " +
      "WHERE messageId = :messageId AND state = 'failed' AND superseded = 0",
  )
  suspend fun supersedeFailedSwipes(messageId: Uuid, now: Long)

  @Query("SELECT * FROM $MESSAGES_TABLE WHERE id = :id")
  suspend fun message(id: Uuid): MessageEntity?

  @Upsert
  suspend fun upsert(draft: SwipeDraftEntity)

  @Query("UPDATE $MESSAGES_TABLE SET shownSwipe = :shownSwipe, $UPDATED_AT_BUMPED_TO_NOW WHERE id = :id")
  suspend fun showSwipe(id: Uuid, shownSwipe: Int, now: Long)

  @Query("DELETE FROM $SWIPE_DRAFTS_TABLE WHERE id = :id")
  suspend fun delete(id: Uuid)

  @Query(
    "$INSERT_TOMBSTONES SELECT '$MESSAGES_TABLE', id, :now, :now FROM $MESSAGES_TABLE " +
      "WHERE id = :id $OR_RENEW_TOMBSTONES",
  )
  suspend fun tombstoneMessage(id: Uuid, now: Long)

  @Query("DELETE FROM $MESSAGES_TABLE WHERE id = :id")
  suspend fun deleteMessage(id: Uuid)
}

@TypeConverters(ChatConverters::class)
internal data class MessagePositionRow(
  val chatId: Uuid,
  val position: Long,
  val shownSwipe: Int,
  val role: MessageRole,
  val hidden: Boolean,
)
