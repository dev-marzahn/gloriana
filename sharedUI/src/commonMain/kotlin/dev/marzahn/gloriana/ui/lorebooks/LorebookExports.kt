package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.files.ExportFailure
import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.logic.lorebook.LorebookExport
import dev.marzahn.gloriana.logic.lorebook.LorebookExportResult
import dev.marzahn.gloriana.ui.files.ExportOutcome
import dev.marzahn.gloriana.ui.files.ExportRuns
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.messages.AppMessages
import kotlin.uuid.Uuid

private val storedLorebookUnreadable = ExportProblem(ExportFailure.StoredFileUnreadable, incompleteFileLeft = false)

class LorebookExports(
  private val files: LorebookExport,
  scope: ApplicationScope,
  messages: AppMessages,
) {
  val runs = ExportRuns(scope, messages) { navigator, id -> navigator.openLorebook(id) }

  fun start(id: Uuid, target: SaveTarget) = runs.start(id, target) {
    when (val result = files.export(id, target.destination)) {
      LorebookExportResult.Exported -> ExportOutcome.Saved
      is LorebookExportResult.Failed -> ExportOutcome.NotSaved(result.problem)
      LorebookExportResult.Unreadable -> ExportOutcome.NotSaved(storedLorebookUnreadable)
      LorebookExportResult.Gone -> ExportOutcome.Gone
    }
  }
}
