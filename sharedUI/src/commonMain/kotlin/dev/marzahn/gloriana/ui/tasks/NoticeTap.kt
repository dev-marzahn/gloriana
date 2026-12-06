package dev.marzahn.gloriana.ui.tasks

import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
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
}

val BackgroundNotice.tap: NoticeTap
  get() = when (this) {
    BackgroundNotice.Starting -> NoticeTap.App
    is BackgroundNotice.OneReply -> NoticeTap.Chat(chatId)
    is BackgroundNotice.Replies -> NoticeTap.Chats
    is BackgroundNotice.OneSummary -> NoticeTap.Chat(chatId)
    is BackgroundNotice.Summaries -> NoticeTap.Chats
    is BackgroundNotice.Import -> NoticeTap.Characters
    BackgroundNotice.ImportNeedsAnswer -> NoticeTap.ImportQuestion
  }
