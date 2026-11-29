package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.chat.file.ChatExport
import dev.marzahn.gloriana.logic.chat.file.ChatExportResult
import dev.marzahn.gloriana.logic.files.ExportFailure
import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.ui.files.ExportOutcome
import dev.marzahn.gloriana.ui.files.ExportRuns
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.messages.AppMessages
import kotlin.uuid.Uuid

private val ChatUnreadable = ExportProblem(ExportFailure.StoredFileUnreadable, incompleteFileLeft = false)

class ChatExports(private val export: ChatExport, scope: ApplicationScope, messages: AppMessages) {
  val runs = ExportRuns(scope, messages) { navigator, id -> navigator.openChat(id) }

  fun start(chatId: Uuid, target: SaveTarget) = runs.start(chatId, target) {
    when (val result = export.export(chatId, target.destination)) {
      ChatExportResult.Exported -> ExportOutcome.Saved
      is ChatExportResult.Failed -> ExportOutcome.NotSaved(result.problem)
      ChatExportResult.Unreadable -> ExportOutcome.NotSaved(ChatUnreadable)
      ChatExportResult.Gone -> ExportOutcome.Gone
    }
  }
}
