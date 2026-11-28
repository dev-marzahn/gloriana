package dev.marzahn.gloriana.logic.tasks

import kotlin.uuid.Uuid

data class TaskProgress(val done: Int, val of: Int)

sealed interface TaskNotice {
  data class Reply(val chatId: Uuid) : TaskNotice

  data class Import(val importing: Int, val progress: TaskProgress, val needsAnswer: Boolean) : TaskNotice
}

sealed interface BackgroundNotice {
  data object Starting : BackgroundNotice

  data class OneReply(val chatId: Uuid) : BackgroundNotice

  data class Replies(val chats: Int) : BackgroundNotice

  data class Import(val importing: Int, val progress: TaskProgress, val replyChats: Int) : BackgroundNotice

  data object ImportNeedsAnswer : BackgroundNotice

  companion object {
    fun of(running: List<TaskNotice>): BackgroundNotice {
      val replyChats = running.filterIsInstance<TaskNotice.Reply>().map { it.chatId }.distinct()
      val import = running.firstNotNullOfOrNull { it as? TaskNotice.Import }
      return when {
        import?.needsAnswer == true -> ImportNeedsAnswer
        import != null -> Import(import.importing, import.progress, replyChats.size)
        replyChats.size == 1 -> OneReply(replyChats.single())
        replyChats.isNotEmpty() -> Replies(replyChats.size)
        else -> Starting
      }
    }
  }
}
