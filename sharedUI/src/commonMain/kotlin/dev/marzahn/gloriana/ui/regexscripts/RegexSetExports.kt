package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.files.ExportFailure
import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.logic.regexscripts.export.RegexSetExport
import dev.marzahn.gloriana.logic.regexscripts.export.RegexSetExportResult
import dev.marzahn.gloriana.ui.files.ExportOutcome
import dev.marzahn.gloriana.ui.files.ExportRuns
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.messages.AppMessages
import kotlin.uuid.Uuid

private val storedRegexSetUnreadable = ExportProblem(ExportFailure.StoredFileUnreadable, incompleteFileLeft = false)

class RegexSetExports(
  private val files: RegexSetExport,
  scope: ApplicationScope,
  messages: AppMessages,
) {
  val runs = ExportRuns(scope, messages) { navigator, id -> navigator.openRegexSet(id) }

  fun exportSet(id: Uuid, target: SaveTarget) = runs.start(id, target) {
    files.exportSet(id, target.destination).toOutcome()
  }

  fun exportScript(setId: Uuid, scriptId: Uuid, target: SaveTarget) = runs.start(setId, target) {
    files.exportScript(setId, scriptId, target.destination).toOutcome()
  }
}

private fun RegexSetExportResult.toOutcome(): ExportOutcome = when (this) {
  RegexSetExportResult.Exported -> ExportOutcome.Saved
  is RegexSetExportResult.Failed -> ExportOutcome.NotSaved(problem)
  RegexSetExportResult.Unreadable -> ExportOutcome.NotSaved(storedRegexSetUnreadable)
  RegexSetExportResult.Gone -> ExportOutcome.Gone
}
