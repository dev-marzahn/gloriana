package dev.marzahn.gloriana.logic.tasks

import kotlin.uuid.Uuid

data class TaskProgress(val done: Int, val of: Int) {
  val current: Int get() = minOf(done + 1, of)
}

sealed interface ImportSource {
  data object Characters : ImportSource

  data object TavoBackup : ImportSource

  data class Bulk(val name: String) : ImportSource
}

sealed interface TaskNotice {
  data class Reply(val chatId: Uuid) : TaskNotice

  data class ImproveWriting(val chatId: Uuid) : TaskNotice

  data class Summary(val chatId: Uuid) : TaskNotice

  data class Import(
    val progress: TaskProgress,
    val needsAnswer: Boolean,
    val source: ImportSource = ImportSource.Characters,
  ) : TaskNotice
}

sealed interface BackgroundNotice {
  data object Starting : BackgroundNotice

  data class OneReply(val chatId: Uuid) : BackgroundNotice

  data class OneImproveWriting(val chatId: Uuid) : BackgroundNotice

  data class Replies(val chats: Int) : BackgroundNotice

  data class OneSummary(val chatId: Uuid) : BackgroundNotice

  data class Summaries(val chats: Int) : BackgroundNotice

  data class Import(
    val progress: TaskProgress,
    val replyChats: Int,
    val source: ImportSource = ImportSource.Characters,
  ) : BackgroundNotice

  data class ImportNeedsAnswer(val source: ImportSource = ImportSource.Characters) : BackgroundNotice

  companion object {
    fun of(running: List<TaskNotice>): BackgroundNotice {
      val replyChats = running.mapNotNull { notice ->
        when (notice) {
          is TaskNotice.Reply -> notice.chatId
          is TaskNotice.ImproveWriting -> notice.chatId
          is TaskNotice.Summary, is TaskNotice.Import -> null
        }
      }.distinct()
      val onlyImproveWriting =
        running.any { it is TaskNotice.ImproveWriting } && running.none { it is TaskNotice.Reply }
      val summaryChats = running.filterIsInstance<TaskNotice.Summary>().map { it.chatId }.distinct()
      val import = running.firstNotNullOfOrNull { it as? TaskNotice.Import }
      return when {
        import?.needsAnswer == true -> ImportNeedsAnswer(import.source)
        import != null -> Import(import.progress, replyChats.size, import.source)
        replyChats.size == 1 && onlyImproveWriting -> OneImproveWriting(replyChats.single())
        replyChats.size == 1 -> OneReply(replyChats.single())
        replyChats.isNotEmpty() -> Replies(replyChats.size)
        summaryChats.size == 1 -> OneSummary(summaryChats.single())
        summaryChats.isNotEmpty() -> Summaries(summaryChats.size)
        else -> Starting
      }
    }
  }
}
