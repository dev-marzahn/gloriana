package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.app.ShippedDefaultsAtStart
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.chat.storage.ChatDao
import dev.marzahn.gloriana.logic.chat.storage.ChatRemovals
import dev.marzahn.gloriana.logic.chat.storage.ChatWrites
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.SummaryLeftOutEvents
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class ChatRepository internal constructor(
  private val dao: ChatDao,
  private val writes: ChatWrites,
  private val removals: ChatRemovals,
  private val openings: ChatOpenings,
  private val targets: ChatSettingTargets,
  private val shippedDefaults: ShippedDefaultsAtStart,
  private val summaryLeftOut: SummaryLeftOutEvents = SummaryLeftOutEvents.None,
) {
  fun chats(): Flow<List<ChatSummary>> = observeChatSummaries(dao)

  internal suspend fun ids(): Set<Uuid> = dao.ids().toSet()

  suspend fun textBefore(chatId: Uuid, position: Long): LatestText? =
    dao.textBefore(chatId, position)?.toLatestText()

  fun chat(id: Uuid): Flow<Chat?> = dao.observeRows(id).map { it?.toChat() }

  suspend fun change(chatId: Uuid, change: ChatSettingChange): ChatChangeResult =
    failingAs(ChatChangeResult.Failed) {
      val result = writes.change(chatId, change, targets::exists)
      if (result == ChatChangeResult.Changed && change is ChatSettingChange.Preset) {
        summaryLeftOut.onChatPresetChanged(chatId)
      }
      result
    }

  suspend fun rename(chatId: Uuid, title: ChatTitle): ChatRenameResult =
    failingAs({ if (it.isStorageFull()) ChatRenameResult.StorageFull else ChatRenameResult.Failed }) {
      writes.rename(chatId, title)
    }

  fun messages(chatId: Uuid): Flow<List<ChatMessage>> =
    dao.observeShownMessages(chatId).map { rows -> rows.map { it.toMessage() } }

  internal suspend fun holdsMessage(chatId: Uuid, messageId: Uuid): Boolean =
    dao.countOfChat(chatId, listOf(messageId)) > 0

  suspend fun newChatDefaults(): NewChatDefaults {
    shippedDefaults.written.await()
    return targets.defaults()
  }

  suspend fun start(chat: NewChat): StartChatResult =
    failingAs({ if (it.isStorageFull()) StartChatResult.StorageFull else StartChatResult.Failed }) {
      writes.start(chat, openings::opening, openings::refusal)
    }

  suspend fun delete(chatId: Uuid): ChatDeleteResult = failingAs(ChatDeleteResult.Failed) {
    if (removals.delete(chatId)) ChatDeleteResult.Deleted else ChatDeleteResult.Gone
  }
}

internal fun GlorianaDatabase.observeChatSummaries(): Flow<List<ChatSummary>> = observeChatSummaries(chatDao())

private fun observeChatSummaries(dao: ChatDao): Flow<List<ChatSummary>> =
  dao.observeList()
    .map { rows -> rows.map { it.toSummary() }.sortedByDescending { it.activeAt } }
    .distinctUntilChanged()

internal suspend fun GlorianaDatabase.chatMessagesSnapshot(chatId: Uuid): List<ChatMessage> =
  chatDao().shownMessages(chatId).map { it.toMessage() }
