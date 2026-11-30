package dev.marzahn.gloriana.logic.chat.storage

import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatOpening
import dev.marzahn.gloriana.logic.chat.ChatRenameResult
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.chat.ChatTitle
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlin.uuid.Uuid

private const val FIRST_POSITION = 0L

internal class ChatWrites(
  private val database: GlorianaDatabase,
  private val dao: ChatDao,
  private val ids: IdFactory,
  private val clock: UpdatedAtClock,
  private val faults: Faults,
) {
  suspend fun start(chat: NewChat, opening: suspend (NewChat) -> ChatOpening): StartChatResult =
    database.writeTransaction {
      when (val opened = opening(chat)) {
        is ChatOpening.Refused -> opened.result
        is ChatOpening.Ready -> StartChatResult.Started(insert(chat, opened.title, opened.greeting))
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

  private suspend fun insert(chat: NewChat, title: String, greeting: String?): Uuid {
    val now = clock.now()
    val chatId = ids.newId()
    dao.insert(ChatEntity(chatId, title, chat.personaId, chat.presetId, chat.connectionId, updatedAt = now))
    dao.insert(ChatCharacterEntity(chatId, chat.characterId, position = 0, updatedAt = now))
    faults.reached(ChatWritePoint.StartChatRowWritten)
    if (greeting != null) {
      val messageId = ids.newId()
      dao.insert(
        MessageEntity(
          id = messageId,
          chatId = chatId,
          position = FIRST_POSITION,
          role = MessageRole.Character,
          speakingCharacterId = chat.characterId,
          hidden = false,
          shownSwipe = 0,
          updatedAt = now,
        ),
      )
      dao.insert(SwipeEntity(ids.newId(), messageId, 0, greeting, reasoning = "", SwipeState.Complete, now))
      faults.reached(ChatWritePoint.StartGreetingWritten)
    }
    return chatId
  }
}
