package dev.marzahn.gloriana.ui.janitor

import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.janitor.JanitorClient
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorImportOutcome
import dev.marzahn.gloriana.logic.janitor.JanitorResult
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSessionCoordinator
import dev.marzahn.gloriana.logic.tasks.ImportSource
import dev.marzahn.gloriana.logic.tasks.TaskNotice
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import dev.marzahn.gloriana.ui.files.ActiveImports
import dev.marzahn.gloriana.ui.files.RunningImport
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.messages.MessageAction
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.janitor_import_failed_snack
import dev.marzahn.gloriana.ui.resources.janitor_imported_leftover_snack
import dev.marzahn.gloriana.ui.resources.janitor_imported_snack
import dev.marzahn.gloriana.ui.resources.janitor_updated_leftover_snack
import dev.marzahn.gloriana.ui.resources.janitor_updated_snack
import dev.marzahn.gloriana.ui.resources.open
import dev.marzahn.gloriana.ui.resources.snack_needs_answer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

sealed interface JanitorImportError {
  data object StorageFull : JanitorImportError

  data object CouldNotSave : JanitorImportError

  data object NeedsSignIn : JanitorImportError

  data object KeysLocked : JanitorImportError

  data object KeysUnavailable : JanitorImportError
}

private data class JanitorViewPresence(
  val browseVisible: Boolean = false,
  val openPreviewId: String? = null,
) {
  val hostsNotices: Boolean get() = browseVisible

  fun showsPreviewOf(cardId: String): Boolean = browseVisible && openPreviewId == cardId
}

data class JanitorPendingQuestion(
  val question: AlreadyInLibrary,
  val showing: Boolean,
)

data class JanitorFailedImport(
  val card: JanitorResult,
  val error: JanitorImportError,
)

data class JanitorNotice(
  val id: Uuid,
  val message: AppMessage,
)

data class JanitorImportState(
  val runningCardId: String? = null,
  val question: JanitorPendingQuestion? = null,
  val failure: JanitorFailedImport? = null,
  val reopenPreviewCard: JanitorResult? = null,
  val notice: JanitorNotice? = null,
)

class JanitorImports(
  private val client: JanitorClient,
  private val runner: TaskRunner,
  private val messages: AppMessages,
  private val activeImports: ActiveImports,
  private val coordinator: JanitorSessionCoordinator,
) {
  private val mutableState = MutableStateFlow(JanitorImportState())
  private val pendingAnswer = MutableStateFlow<CompletableDeferred<AlreadyInLibraryAnswer>?>(null)
  private val viewPresence = MutableStateFlow(JanitorViewPresence())

  val state: StateFlow<JanitorImportState> = mutableState.asStateFlow()

  val anyImportRunning: Flow<Boolean> = activeImports.anyRunning()

  fun setBrowseVisible(visible: Boolean) {
    viewPresence.update { it.copy(browseVisible = visible) }
    if (!visible) mutableState.update { it.copy(notice = null) }
  }

  fun setOpenPreview(cardId: String?) {
    val previous = viewPresence.value.openPreviewId
    viewPresence.update { it.copy(openPreviewId = cardId) }
    if (cardId != previous) mutableState.update { it.copy(notice = null) }
  }

  fun consumeNotice(id: Uuid) {
    mutableState.update { state ->
      if (state.notice?.id == id) state.copy(notice = null) else state
    }
  }

  fun consumeReopenPreview() {
    mutableState.update { it.copy(reopenPreviewCard = null) }
  }

  fun clearFailure(cardId: String? = null) {
    mutableState.update { state ->
      if (cardId == null || state.failure?.card?.id == cardId) state.copy(failure = null) else state
    }
  }

  fun answer(answer: AlreadyInLibraryAnswer) {
    pendingAnswer.value?.complete(answer)
  }

  fun start(card: JanitorResult): Boolean {
    val lease = activeImports.claim(RunningImport.Janitor, reentrant = false) ?: return false
    mutableState.update { it.copy(runningCardId = card.id, failure = null, notice = null) }
    val notice = MutableStateFlow<TaskNotice>(
      TaskNotice.Import(TaskProgress(done = 0, of = 1), needsAnswer = false, source = ImportSource.Characters),
    )
    runner.launch(notice, onBackgroundTimeOut = { lease.release() }) {
      try {
        val outcome = client.importCard(
          id = card.id,
          alreadyInLibrary = AlreadyInLibraryQuestion { question -> ask(question, notice) },
        )
        handleOutcome(card, outcome)
      } finally {
        lease.release()
        mutableState.update { state ->
          if (state.runningCardId == card.id) state.copy(runningCardId = null) else state
        }
      }
    }
    return true
  }

  private suspend fun ask(
    question: AlreadyInLibrary,
    notice: MutableStateFlow<TaskNotice>,
  ): AlreadyInLibraryAnswer {
    val deferred = CompletableDeferred<AlreadyInLibraryAnswer>().also { pendingAnswer.value = it }
    val showing = viewPresence.value.browseVisible
    mutableState.update { it.copy(question = JanitorPendingQuestion(question, showing)) }
    notice.value = importNotice(needsAnswer = true)
    if (!showing) {
      messages.show(
        AppMessage(
          text = getString(Res.string.snack_needs_answer),
          action = MessageAction(getString(Res.string.open)) { navigator ->
            navigator.openJanitorBrowse {
              mutableState.update { state -> state.copy(question = state.question?.copy(showing = true)) }
            }
          },
        ),
      )
    }
    return try {
      deferred.await()
    } finally {
      pendingAnswer.value = null
      mutableState.update { it.copy(question = null) }
      notice.value = importNotice(needsAnswer = false)
    }
  }

  private suspend fun handleOutcome(card: JanitorResult, outcome: JanitorImportOutcome) {
    when (outcome) {
      is JanitorImportOutcome.Failed -> recordFailure(card, outcome.failure.toImportError())
      is JanitorImportOutcome.Completed -> {
        val (id, updated) = when (val result = outcome.result) {
          is FileImportResult.Imported -> result.id to false
          is FileImportResult.Updated -> result.id to true
          FileImportResult.LeftOut -> return
          is FileImportResult.Failed -> {
            recordFailure(card, result.reason.toImportError())
            return
          }
        }
        announce(importedMessage(card.name, id, updated, outcome.leftoverChatOnAccount))
      }
    }
  }

  private suspend fun recordFailure(card: JanitorResult, error: JanitorImportError) {
    if (error == JanitorImportError.NeedsSignIn) coordinator.signOut()
    mutableState.update { it.copy(failure = JanitorFailedImport(card, error)) }
    if (!viewPresence.value.showsPreviewOf(card.id)) {
      announce(
        AppMessage(
          text = getString(Res.string.janitor_import_failed_snack, card.name),
          action = MessageAction(getString(Res.string.open)) { navigator ->
            navigator.openJanitorBrowse {
              mutableState.update { it.copy(reopenPreviewCard = card) }
            }
          },
        ),
      )
    }
  }

  fun announce(message: AppMessage) {
    if (viewPresence.value.hostsNotices) {
      mutableState.update { it.copy(notice = JanitorNotice(Uuid.random(), message)) }
    } else {
      messages.show(message)
    }
  }
}

private suspend fun importedMessage(name: String, id: Uuid, updated: Boolean, leftoverChat: Boolean): AppMessage {
  val textRes = when {
    updated && leftoverChat -> Res.string.janitor_updated_leftover_snack
    updated -> Res.string.janitor_updated_snack
    leftoverChat -> Res.string.janitor_imported_leftover_snack
    else -> Res.string.janitor_imported_snack
  }
  return AppMessage(
    text = getString(textRes, name),
    action = MessageAction(getString(Res.string.open)) { navigator ->
      navigator.openImportedFromJanitor(id)
    },
  )
}

private fun importNotice(needsAnswer: Boolean): TaskNotice =
  TaskNotice.Import(TaskProgress(done = 0, of = 1), needsAnswer = needsAnswer, source = ImportSource.Characters)

private fun JanitorFailure.toImportError(): JanitorImportError = toNetworkErrorOrNull() ?: when (this) {
  JanitorFailure.NeedsSignIn -> JanitorImportError.NeedsSignIn
  JanitorFailure.KeysLocked -> JanitorImportError.KeysLocked
  JanitorFailure.KeysUnavailable -> JanitorImportError.KeysUnavailable
  else -> JanitorNetworkError.Unreadable
}

private fun ImportFailure.toImportError(): JanitorImportError = when (this) {
  ImportFailure.StorageFull -> JanitorImportError.StorageFull
  else -> JanitorImportError.CouldNotSave
}
