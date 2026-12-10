package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatOpening
import dev.marzahn.gloriana.logic.chat.ChatRenameResult
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.chat.ChatTitle
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.GREETING_POSITION
import dev.marzahn.gloriana.logic.chat.ImportedChat
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.SaveStep
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import dev.marzahn.gloriana.logic.variables.storage.VariableRowWrites
import kotlin.uuid.Uuid

internal class ChatWrites(
  private val database: GlorianaDatabase,
  private val dao: ChatDao,
  private val variables: VariableRowWrites,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
) {
  suspend fun start(
    chat: NewChat,
    opening: suspend (chat: NewChat, chatId: Uuid) -> ChatOpening,
    refusal: suspend (chat: NewChat) -> StartChatResult?,
  ): StartChatResult {
    val chatId = ids.newId()
    return when (val opened = opening(chat, chatId)) {
      is ChatOpening.Refused -> opened.result
      is ChatOpening.Ready -> database.writeTransaction {
        refusal(chat) ?: StartChatResult.Started(insert(chat, chatId, opened))
      }
    }
  }

  suspend fun change(
    chatId: Uuid,
    change: ChatSettingChange,
    exists: suspend (ChatSettingChange) -> Boolean,
  ): ChatChangeResult = database.writeTransaction {
    if (!exists(change)) return@writeTransaction ChatChangeResult.PickedGone
    val now = clock.now()
    val changedRows = when (change) {
      is ChatSettingChange.Persona -> dao.setPersona(chatId, change.id, now)
      is ChatSettingChange.Preset -> dao.setPreset(chatId, change.id, now)
      is ChatSettingChange.Connection -> dao.setConnection(chatId, change.id, now)
    }
    faults.reached(ChatWritePoint.SettingWritten)
    if (changedRows == 0) ChatChangeResult.ChatGone else ChatChangeResult.Changed
  }

  suspend fun rename(chatId: Uuid, title: ChatTitle): ChatRenameResult = database.writeTransaction {
    val changedRows = dao.setTitle(chatId, title.text, clock.now())
    faults.reached(ChatWritePoint.TitleWritten)
    if (changedRows == 0) ChatRenameResult.ChatGone else ChatRenameResult.Renamed
  }

  suspend fun import(chat: ImportedChat, afterInsert: SaveStep = SaveStep.None): Uuid = database.writeTransaction {
    val chatId = ids.newId()
    val now = clock.now()
    dao.insert(ChatEntity(chatId, chat.title, chat.personaId, chat.presetId, connectionId = null, updatedAt = now))
    chat.characterIds.forEachIndexed { position, characterId ->
      dao.insert(ChatCharacterEntity(chatId, characterId, position = position, updatedAt = now))
    }
    val messageEntities = mutableListOf<MessageEntity>()
    val swipeEntities = mutableListOf<SwipeEntity>()
    chat.messages.forEachIndexed { index, message ->
      val messageId = ids.newId()
      messageEntities += MessageEntity(
        id = messageId,
        chatId = chatId,
        position = index.toLong(),
        role = message.role,
        speakingCharacterId = message.speakingCharacterId,
        hidden = message.hidden,
        shownSwipe = message.shownSwipe,
        updatedAt = now,
      )
      message.swipes.forEachIndexed { swipeIndex, swipe ->
        swipeEntities += SwipeEntity(
          id = ids.newId(),
          messageId = messageId,
          swipeIndex = swipeIndex,
          text = swipe.text,
          reasoning = swipe.reasoning,
          state = SwipeState.Complete,
          updatedAt = now,
          failedLogId = null,
        )
      }
    }
    if (messageEntities.isNotEmpty()) dao.insertMessages(messageEntities)
    if (swipeEntities.isNotEmpty()) dao.insertSwipes(swipeEntities)
    afterInsert.inSaveOf(chatId)
    faults.reached(ChatWritePoint.ImportChatWritten)
    chatId
  }

  private suspend fun insert(chat: NewChat, chatId: Uuid, opened: ChatOpening.Ready): Uuid {
    val now = clock.now()
    dao.insert(ChatEntity(chatId, opened.title, chat.personaId, chat.presetId, chat.connectionId, updatedAt = now))
    dao.insert(ChatCharacterEntity(chatId, chat.characterId, position = 0, updatedAt = now))
    faults.reached(ChatWritePoint.StartChatRowWritten)
    check(variables.replay(chatId, opened.variableChanges)) { "The chat row written in this transaction is gone" }
    val greeting = opened.greeting
    if (greeting != null) {
      val messageId = ids.newId()
      dao.insert(
        MessageEntity(
          id = messageId,
          chatId = chatId,
          position = GREETING_POSITION,
          role = MessageRole.Character,
          speakingCharacterId = chat.characterId,
          hidden = false,
          shownSwipe = 0,
          updatedAt = now,
        ),
      )
      dao.insert(SwipeEntity(ids.newId(), messageId, 0, greeting, "", SwipeState.Complete, now, failedLogId = null))
      faults.reached(ChatWritePoint.StartGreetingWritten)
    }
    return chatId
  }
}
