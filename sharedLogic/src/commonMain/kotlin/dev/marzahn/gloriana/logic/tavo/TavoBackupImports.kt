package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.tasks.ImportSource
import dev.marzahn.gloriana.logic.tasks.ProcessHold
import dev.marzahn.gloriana.logic.tasks.TaskNotice
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlin.concurrent.Volatile

class TavoBackupImports(
  private val importer: TavoBackupImporter,
  private val runner: TaskRunner,
  private val log: ProblemLog,
) {
  private val mutableState = MutableStateFlow<TavoBackupImportState>(TavoBackupImportState.Idle)
  private val pendingAnswer = MutableStateFlow<CompletableDeferred<AlreadyInLibraryAnswer>?>(null)

  val state: StateFlow<TavoBackupImportState> = mutableState.asStateFlow()

  val backgroundRefused: Flow<Boolean> = combine(mutableState, runner.processHold) { current, hold ->
    current is TavoBackupImportState.Running && hold == ProcessHold.Refused
  }.distinctUntilChanged()

  fun start(file: PickedFile): Job? {
    val initial = TavoBackupImportState.Running(
      file.name,
      TaskProgress(done = 0, of = 0),
      reading = true,
      kinds = emptyList(),
    )
    while (true) {
      val current = mutableState.value
      if (current is TavoBackupImportState.Running) return null
      if (mutableState.compareAndSet(current, initial)) break
    }
    val notice = MutableStateFlow(
      TaskNotice.Import(TaskProgress(done = 0, of = 0), needsAnswer = false, source = ImportSource.TavoBackup),
    )
    val latest = LatestProgress()
    return runner.launch(
      notice = notice,
      onBackgroundTimeOut = { finishTimedOut(file.name, latest.value) },
    ) {
      runImport(file, notice, latest)
    }
  }

  fun answer(answer: AlreadyInLibraryAnswer) {
    pendingAnswer.value?.complete(answer)
  }

  fun dismiss() {
    mutableState.update { current ->
      if (current is TavoBackupImportState.Finished) TavoBackupImportState.Idle else current
    }
  }

  private suspend fun runImport(
    file: PickedFile,
    notice: MutableStateFlow<TaskNotice.Import>,
    latest: LatestProgress,
  ) {
    val outcome = try {
      failingAs({ cause ->
        log.record("A Tavo backup import failed", cause)
        TavoBackupImportOutcome.Failed(TavoBackupProblem.Damaged)
      }) {
        importer.import(file, { question -> ask(question, notice) }) { update ->
          latest.value = update
          val noticeProgress = if (update.reading) TaskProgress(done = 0, of = 0) else update.progress
          notice.update { it.copy(progress = noticeProgress) }
          mutableState.update { current ->
            if (current is TavoBackupImportState.Running) {
              current.copy(progress = update.progress, reading = update.reading, kinds = update.kinds)
            } else {
              current
            }
          }
        }
      }
    } catch (cancelled: CancellationException) {
      resetToIdle()
      throw cancelled
    }
    mutableState.value = TavoBackupImportState.Finished(file.name, outcome)
  }

  private fun resetToIdle() {
    pendingAnswer.value = null
    mutableState.update { current ->
      if (current is TavoBackupImportState.Running) TavoBackupImportState.Idle else current
    }
  }

  private suspend fun ask(
    question: AlreadyInLibrary,
    notice: MutableStateFlow<TaskNotice.Import>,
  ): AlreadyInLibraryAnswer {
    val deferred = CompletableDeferred<AlreadyInLibraryAnswer>()
    pendingAnswer.value = deferred
    notice.update { it.copy(needsAnswer = true) }
    mutableState.update { current ->
      if (current is TavoBackupImportState.Running) current.copy(question = question) else current
    }
    return try {
      deferred.await()
    } finally {
      pendingAnswer.compareAndSet(deferred, null)
      notice.update { it.copy(needsAnswer = false) }
      mutableState.update { current ->
        if (current is TavoBackupImportState.Running) current.copy(question = null) else current
      }
    }
  }

  private fun finishTimedOut(fileName: String, latest: TavoImportProgress) {
    pendingAnswer.value = null
    mutableState.value = TavoBackupImportState.Finished(fileName, TavoBackupImportOutcome.Cut(latest.cutReport()))
  }
}

private class LatestProgress {
  @Volatile
  var value: TavoImportProgress = TavoImportProgress(
    TaskProgress(done = 0, of = 0),
    reading = true,
    kinds = emptyList(),
  )
}
