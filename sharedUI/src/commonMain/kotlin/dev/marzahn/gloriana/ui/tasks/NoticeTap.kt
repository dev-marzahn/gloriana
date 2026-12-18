package dev.marzahn.gloriana.ui.tasks

import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.logic.tasks.ImportSource
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
sealed interface NoticeTap {
  @Serializable
  data object App : NoticeTap

  @Serializable
  data class Chat(val id: Uuid) : NoticeTap

  @Serializable
  data object Chats : NoticeTap

  @Serializable
  data object Characters : NoticeTap

  @Serializable
  data object ImportQuestion : NoticeTap

  @Serializable
  data object TavoImport : NoticeTap

  @Serializable
  data object BulkImport : NoticeTap
}

val BackgroundNotice.tap: NoticeTap
  get() = when (this) {
    BackgroundNotice.Starting -> NoticeTap.App
    is BackgroundNotice.OneReply -> NoticeTap.Chat(chatId)
    is BackgroundNotice.OneImproveWriting -> NoticeTap.Chat(chatId)
    is BackgroundNotice.Replies -> NoticeTap.Chats
    is BackgroundNotice.OneSummary -> NoticeTap.Chat(chatId)
    is BackgroundNotice.Summaries -> NoticeTap.Chats
    is BackgroundNotice.Import -> when (source) {
      ImportSource.Characters -> NoticeTap.Characters
      ImportSource.TavoBackup -> NoticeTap.TavoImport
      is ImportSource.Bulk -> NoticeTap.BulkImport
    }
    is BackgroundNotice.ImportNeedsAnswer -> when (source) {
      ImportSource.Characters -> NoticeTap.ImportQuestion
      ImportSource.TavoBackup -> NoticeTap.TavoImport
      is ImportSource.Bulk -> NoticeTap.BulkImport
    }
  }
