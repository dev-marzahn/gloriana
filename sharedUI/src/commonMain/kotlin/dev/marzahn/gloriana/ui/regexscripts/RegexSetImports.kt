package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.regexscripts.import.RegexSetZipImportFailure
import dev.marzahn.gloriana.logic.regexscripts.import.RegexSetZipImportResult
import dev.marzahn.gloriana.logic.regexscripts.import.RegexSetZipImporter
import dev.marzahn.gloriana.logic.regexscripts.import.RegexZipSkipReason
import dev.marzahn.gloriana.logic.regexscripts.import.SkippedRegexZipEntry
import dev.marzahn.gloriana.ui.files.ActiveImports
import dev.marzahn.gloriana.ui.files.RunningImport
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.messages.MessageAction
import dev.marzahn.gloriana.ui.navigation.PageOpener
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.open
import dev.marzahn.gloriana.ui.resources.regex_set_imported_snack
import dev.marzahn.gloriana.ui.resources.regex_zip_failed_headline
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

sealed interface RegexImportFailureKind {
  data object NoValidScripts : RegexImportFailureKind

  data class NoneImported(val skippedFiles: List<SkippedRegexZipEntry>) : RegexImportFailureKind

  data object Unsafe : RegexImportFailureKind

  data object StorageFull : RegexImportFailureKind

  data object Failed : RegexImportFailureKind
}

data class RegexImportFailureNote(
  val id: Long,
  val fileName: String,
  val kind: RegexImportFailureKind,
)

data class RegexSetImportState(
  val runningFileName: String? = null,
  val failure: RegexImportFailureNote? = null,
  val nextId: Long = 0,
) {
  val isRunning: Boolean get() = runningFileName != null
}

private data class ImportedRegexSet(val id: Uuid, val name: String, val scriptCount: Int)

class RegexSetImports(
  private val importer: RegexSetZipImporter,
  private val sessions: RegexSetSessions,
  private val scope: ApplicationScope,
  private val messages: AppMessages,
  private val activeImports: ActiveImports,
) {
  private val mutableState = MutableStateFlow(RegexSetImportState())
  private val pages = PageOpener<ImportedRegexSet> { imported ->
    scope.launch { showImportedSnack(imported, withOpen = true) }
  }

  val state: StateFlow<RegexSetImportState> = mutableState.asStateFlow()

  val otherImportRunning: Flow<Boolean> = activeImports.otherRunning(RunningImport.RegexSets)

  suspend fun openPagesWhileShown(open: (Uuid) -> Unit): Nothing = pages.openWhileShown { open(it.id) }

  fun start(file: PickedFile): Boolean {
    val lease = activeImports.claim(RunningImport.RegexSets, reentrant = false) ?: return false
    mutableState.update { it.copy(runningFileName = file.name, failure = null) }
    scope.launch {
      try {
        when (val result = importer.import(file)) {
          is RegexSetZipImportResult.Imported -> {
            sessions.importNotes.setSkippedImportFiles(result.set.id, result.skippedFiles)
            mutableState.update { it.copy(runningFileName = null) }
            val imported = ImportedRegexSet(result.set.id, result.set.name, result.set.scripts.size)
            if (pages.offer(imported)) {
              showImportedSnack(imported, withOpen = false)
            } else {
              showImportedSnack(imported, withOpen = true)
            }
          }
          is RegexSetZipImportResult.NoValidScripts ->
            recordFailure(file.name, result.toFailureKind())
          is RegexSetZipImportResult.Failed ->
            recordFailure(file.name, result.reason.toFailureKind())
        }
      } finally {
        lease.release()
      }
    }
    return true
  }

  fun dismissFailure() = mutableState.update { it.copy(failure = null) }

  private suspend fun recordFailure(fileName: String, kind: RegexImportFailureKind) {
    mutableState.update { current ->
      current.copy(
        runningFileName = null,
        failure = RegexImportFailureNote(current.nextId, fileName, kind),
        nextId = current.nextId + 1,
      )
    }
    if (!pages.shown) {
      val open = MessageAction(getString(Res.string.open)) { it.showRegexSets() }
      messages.show(AppMessage(getString(Res.string.regex_zip_failed_headline, fileName), open))
    }
  }

  private suspend fun showImportedSnack(imported: ImportedRegexSet, withOpen: Boolean) {
    val text = getPluralString(
      Res.plurals.regex_set_imported_snack,
      imported.scriptCount,
      imported.name,
      imported.scriptCount,
    )
    val action = if (withOpen) MessageAction(getString(Res.string.open)) { it.openRegexSet(imported.id) } else null
    messages.show(AppMessage(text, action))
  }
}

private fun RegexSetZipImportResult.NoValidScripts.toFailureKind(): RegexImportFailureKind =
  if (skippedFiles.all { it.reason == RegexZipSkipReason.NotARegexScript }) {
    RegexImportFailureKind.NoValidScripts
  } else {
    RegexImportFailureKind.NoneImported(skippedFiles)
  }

private fun RegexSetZipImportFailure.toFailureKind(): RegexImportFailureKind = when (this) {
  RegexSetZipImportFailure.Unsafe -> RegexImportFailureKind.Unsafe
  RegexSetZipImportFailure.StorageFull -> RegexImportFailureKind.StorageFull
  RegexSetZipImportFailure.CantBeOpened,
  RegexSetZipImportFailure.Damaged,
  RegexSetZipImportFailure.CouldNotSave,
  -> RegexImportFailureKind.Failed
}
