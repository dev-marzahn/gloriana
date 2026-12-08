package dev.marzahn.gloriana.ui.tasks

import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.logic.tasks.ImportSource
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.task_import_needs_answer_title
import dev.marzahn.gloriana.ui.resources.task_import_progress
import dev.marzahn.gloriana.ui.resources.task_import_progress_and_replies
import dev.marzahn.gloriana.ui.resources.task_import_title
import dev.marzahn.gloriana.ui.resources.task_replies_title
import dev.marzahn.gloriana.ui.resources.task_starting_title
import dev.marzahn.gloriana.ui.resources.task_summaries_title
import dev.marzahn.gloriana.ui.resources.task_tavo_import_title
import dev.marzahn.gloriana.ui.resources.tavo_import_reading
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

data class DrawnNotice(val title: String, val text: String?, val progress: TaskProgress?, val tap: NoticeTap)

suspend fun BackgroundNotice.drawn(): DrawnNotice = when (this) {
  BackgroundNotice.Starting -> titleOnly(getString(Res.string.task_starting_title))
  is BackgroundNotice.OneReply -> titleOnly(getPluralString(Res.plurals.task_replies_title, 1, 1))
  is BackgroundNotice.Replies -> titleOnly(getPluralString(Res.plurals.task_replies_title, chats, chats))
  is BackgroundNotice.OneSummary -> titleOnly(getPluralString(Res.plurals.task_summaries_title, 1, 1))
  is BackgroundNotice.Summaries -> titleOnly(getPluralString(Res.plurals.task_summaries_title, chats, chats))
  is BackgroundNotice.Import -> {
    val title = when (source) {
      ImportSource.Characters -> getString(Res.string.task_import_title)
      ImportSource.TavoBackup -> getString(Res.string.task_tavo_import_title)
    }
    DrawnNotice(title, importText(), progress.takeIf { it.of > 0 }, tap)
  }
  is BackgroundNotice.ImportNeedsAnswer -> titleOnly(getString(Res.string.task_import_needs_answer_title))
}

private fun BackgroundNotice.titleOnly(title: String) = DrawnNotice(title, text = null, progress = null, tap)

private suspend fun BackgroundNotice.Import.importText(): String {
  if (source == ImportSource.TavoBackup && progress.of == 0) return getString(Res.string.tavo_import_reading)
  val shown = if (source == ImportSource.TavoBackup) progress.done else progress.current
  return if (replyChats == 0) {
    getString(Res.string.task_import_progress, shown, progress.of)
  } else {
    getPluralString(Res.plurals.task_import_progress_and_replies, replyChats, shown, progress.of, replyChats)
  }
}
