package dev.marzahn.gloriana.logic.importing

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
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
import kotlin.uuid.Uuid

sealed interface ImportTaskState<out Meta, out Kind, out Report, out Problem> {
  data object Idle : ImportTaskState<Nothing, Nothing, Nothing, Nothing>

  data class Running<out Meta, out Kind>(
    val sourceName: String,
    val meta: Meta,
    val progress: TaskProgress,
    val reading: Boolean,
    val kinds: List<KindProgress<Kind>>,
    val question: AlreadyInLibrary? = null,
  ) : ImportTaskState<Meta, Kind, Nothing, Nothing>

  data class Finished<out Meta, out Report, out Problem>(
    val sourceName: String,
    val meta: Meta,
    val outcome: ImportOutcome<Report, Problem>,
    val runId: Uuid = Uuid.random(),
  ) : ImportTaskState<Meta, Nothing, Report, Problem>
}

internal class ImportTaskHolder<Meta, Kind, Report, Problem>(
  private val runner: TaskRunner,
  private val log: ProblemLog,
  private val logMessage: String,
  private val emptyReport: Report,
  private val onUnexpectedFailure: (ImportProgress<Kind, Report>, Exception) -> ImportOutcome<Report, Problem>,
) {
  private val mutableState = MutableStateFlow<ImportTaskState<Meta, Kind, Report, Problem>>(ImportTaskState.Idle)
  private val pendingAnswer = MutableStateFlow<CompletableDeferred<AlreadyInLibraryAnswer>?>(null)
  @Volatile
  private var currentMeta: ActiveMeta<Meta>? = null

  val state: StateFlow<ImportTaskState<Meta, Kind, Report, Problem>> = mutableState.asStateFlow()

  val backgroundRefused: Flow<Boolean> = combine(mutableState, runner.processHold) { current, hold ->
    current is ImportTaskState.Running && hold == ProcessHold.Refused
  }.distinctUntilChanged()

  fun start(
    sourceName: String,
    meta: Meta,
    noticeSource: ImportSource,
    work: suspend (
      alreadyInLibrary: AlreadyInLibraryQuestion,
      onProgress: (ImportProgress<Kind, Report>) -> Unit,
    ) -> ImportOutcome<Report, Problem>,
  ): Job? {
    val initial = ImportTaskState.Running<Meta, Kind>(
      sourceName = sourceName,
      meta = meta,
      progress = TaskProgress(done = 0, of = 0),
      reading = true,
      kinds = emptyList(),
    )
    while (true) {
      val current = mutableState.value
      if (current is ImportTaskState.Running) return null
      if (mutableState.compareAndSet(current, initial)) break
    }
    val activeMeta = ActiveMeta(meta)
    currentMeta = activeMeta
    val notice = MutableStateFlow(
      TaskNotice.Import(TaskProgress(done = 0, of = 0), needsAnswer = false, source = noticeSource),
    )
    val latest = LatestImportProgress<Kind, Report>(emptyReport)
    return runner.launch(
      notice = notice,
      onBackgroundTimeOut = { finishTimedOut(sourceName, activeMeta.value, latest.value) },
    ) {
      runImport(sourceName, activeMeta, notice, latest, work)
    }
  }

  fun updateMeta(meta: Meta) {
    currentMeta?.value = meta
    mutableState.update { current ->
      if (current is ImportTaskState.Running) current.copy(meta = meta) else current
    }
  }

  fun answer(answer: AlreadyInLibraryAnswer) {
    pendingAnswer.value?.complete(answer)
  }

  fun dismiss() {
    mutableState.update { current ->
      if (current is ImportTaskState.Finished) ImportTaskState.Idle else current
    }
  }

  private suspend fun runImport(
    sourceName: String,
    activeMeta: ActiveMeta<Meta>,
    notice: MutableStateFlow<TaskNotice.Import>,
    latest: LatestImportProgress<Kind, Report>,
    work: suspend (
      alreadyInLibrary: AlreadyInLibraryQuestion,
      onProgress: (ImportProgress<Kind, Report>) -> Unit,
    ) -> ImportOutcome<Report, Problem>,
  ) {
    val outcome = try {
      failingAs({ cause ->
        log.record(logMessage, cause)
        onUnexpectedFailure(latest.value, cause)
      }) {
        work(AlreadyInLibraryQuestion { question -> ask(question, notice) }) { update ->
          latest.value = update
          val noticeProgress = if (update.reading) TaskProgress(done = 0, of = 0) else update.progress
          notice.update { it.copy(progress = noticeProgress) }
          mutableState.update { current ->
            if (current is ImportTaskState.Running) {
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
    mutableState.value = ImportTaskState.Finished(sourceName, activeMeta.value, outcome)
  }

  private fun resetToIdle() {
    pendingAnswer.value = null
    mutableState.update { current ->
      if (current is ImportTaskState.Running) ImportTaskState.Idle else current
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
      if (current is ImportTaskState.Running) current.copy(question = question) else current
    }
    return try {
      deferred.await()
    } finally {
      pendingAnswer.compareAndSet(deferred, null)
      notice.update { it.copy(needsAnswer = false) }
      mutableState.update { current ->
        if (current is ImportTaskState.Running) current.copy(question = null) else current
      }
    }
  }

  private fun finishTimedOut(sourceName: String, meta: Meta, latest: ImportProgress<Kind, Report>) {
    pendingAnswer.value = null
    mutableState.value = ImportTaskState.Finished(sourceName, meta, ImportOutcome.Cut(latest.cutReport()))
  }
}

private class ActiveMeta<Meta>(
  @Volatile
  var value: Meta,
)

private class LatestImportProgress<Kind, Report>(emptyReport: Report) {
  @Volatile
  var value: ImportProgress<Kind, Report> = ImportProgress(
    progress = TaskProgress(done = 0, of = 0),
    reading = true,
    kinds = emptyList(),
    buildCutReport = { emptyReport },
  )
}
