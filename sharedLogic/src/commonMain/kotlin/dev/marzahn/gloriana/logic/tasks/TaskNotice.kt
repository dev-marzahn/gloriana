package dev.marzahn.gloriana.logic.tasks

import kotlin.uuid.Uuid

data class TaskProgress(val done: Int, val of: Int) {
  val current: Int get() = minOf(done + 1, of)
}

sealed interface TaskNotice {
  data class Reply(val chatId: Uuid) : TaskNotice

  data class Summary(val chatId: Uuid) : TaskNotice

  data class Import(val progress: TaskProgress, val needsAnswer: Boolean) : TaskNotice
}

sealed interface BackgroundNotice {
  data object Starting : BackgroundNotice

  data class OneReply(val chatId: Uuid) : BackgroundNotice

  data class Replies(val chats: Int) : BackgroundNotice

  data class OneSummary(val chatId: Uuid) : BackgroundNotice

  data class Summaries(val chats: Int) : BackgroundNotice

  data class Import(val progress: TaskProgress, val replyChats: Int) : BackgroundNotice

  data object ImportNeedsAnswer : BackgroundNotice

  companion object {
    fun of(running: List<TaskNotice>): BackgroundNotice {
      val replyChats = running.filterIsInstance<TaskNotice.Reply>().map { it.chatId }.distinct()
      val summaryChats = running.filterIsInstance<TaskNotice.Summary>().map { it.chatId }.distinct()
      val import = running.firstNotNullOfOrNull { it as? TaskNotice.Import }
      return when {
        import?.needsAnswer == true -> ImportNeedsAnswer
        import != null -> Import(import.progress, replyChats.size)
        replyChats.size == 1 -> OneReply(replyChats.single())
        replyChats.isNotEmpty() -> Replies(replyChats.size)
        summaryChats.size == 1 -> OneSummary(summaryChats.single())
        summaryChats.isNotEmpty() -> Summaries(summaryChats.size)
        else -> Starting
      }
    }
  }
}
