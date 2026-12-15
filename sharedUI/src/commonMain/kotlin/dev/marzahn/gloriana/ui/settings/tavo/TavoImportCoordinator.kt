package dev.marzahn.gloriana.ui.settings.tavo

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportOutcome
import dev.marzahn.gloriana.logic.tavo.TavoBackupImportState
import dev.marzahn.gloriana.logic.tavo.TavoBackupImports
import dev.marzahn.gloriana.logic.tavo.TavoItemFailure
import dev.marzahn.gloriana.ui.files.ActiveImports
import dev.marzahn.gloriana.ui.files.ImportLease
import dev.marzahn.gloriana.ui.files.RunningImport
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.messages.MessageAction
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.open
import dev.marzahn.gloriana.ui.resources.snack_needs_answer
import dev.marzahn.gloriana.ui.resources.snack_tavo_imported
import dev.marzahn.gloriana.ui.resources.snack_tavo_imported_failed
import dev.marzahn.gloriana.ui.resources.snack_tavo_not_imported
import dev.marzahn.gloriana.ui.resources.snack_tavo_timeout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

class TavoImportCoordinator(
  private val imports: TavoBackupImports,
  private val activeImports: ActiveImports,
  private val messages: AppMessages,
  scope: ApplicationScope,
) {
  private val pageShown = MutableStateFlow(false)
  private val settingsShown = MutableStateFlow(false)
  private val activeLease = MutableStateFlow<ImportLease?>(null)

  val state: StateFlow<TavoBackupImportState> get() = imports.state

  val backgroundRefused: Flow<Boolean> get() = imports.backgroundRefused

  val otherImportRunning: Flow<Boolean> = activeImports.otherRunning(RunningImport.TavoBackup)

  init {
    scope.launch { observeState() }
  }

  fun start(file: PickedFile): Boolean {
    val lease = activeImports.claim(RunningImport.TavoBackup, reentrant = false) ?: return false
    activeLease.value = lease
    val started = imports.start(file) != null
    if (!started) releaseLease()
    return started
  }

  private fun releaseLease() {
    activeLease.value?.release()
    activeLease.value = null
  }

  fun answer(answer: AlreadyInLibraryAnswer) {
    imports.answer(answer)
  }

  fun onSettingsShown(shown: Boolean) {
    settingsShown.value = shown
  }

  fun onPageShown(shown: Boolean) {
    pageShown.value = shown
  }

  private suspend fun observeState() {
    var wasRunning = false
    var askedQuestion: AlreadyInLibrary? = null
    imports.state.collect { current ->
      when (current) {
        ImportTaskState.Idle -> {
          releaseLease()
          wasRunning = false
          askedQuestion = null
        }
        is ImportTaskState.Running -> {
          wasRunning = true
          val question = current.question
          if (question != null && question != askedQuestion && !pageShown.value) {
            showNeedsAnswer()
          }
          askedQuestion = question
        }
        is ImportTaskState.Finished -> {
          releaseLease()
          if (wasRunning && !settingsShown.value && !pageShown.value) announceFinished(current.outcome)
          wasRunning = false
          askedQuestion = null
        }
      }
    }
  }

  private suspend fun showNeedsAnswer() {
    messages.show(
      AppMessage(
        getString(Res.string.snack_needs_answer),
        MessageAction(getString(Res.string.open)) { it.openTavoImport() },
      ),
    )
  }

  private suspend fun announceFinished(outcome: TavoBackupImportOutcome) {
    val text = when (outcome) {
      is ImportOutcome.Completed -> {
        val failed = outcome.report.failed.size
        if (failed > 0) {
          getPluralString(Res.plurals.snack_tavo_imported_failed, failed, failed)
        } else {
          val imported = outcome.report.imported.size
          getPluralString(Res.plurals.snack_tavo_imported, imported, imported)
        }
      }
      is ImportOutcome.Cut -> {
        val notImported = outcome.report.failed.count { it.reason == TavoItemFailure.BackgroundTimeRanOut }
        getPluralString(Res.plurals.snack_tavo_timeout, notImported, notImported)
      }
      is ImportOutcome.Failed -> getString(Res.string.snack_tavo_not_imported)
    }
    messages.show(
      AppMessage(text, MessageAction(getString(Res.string.open)) { it.openTavoImport() }),
    )
  }
}
