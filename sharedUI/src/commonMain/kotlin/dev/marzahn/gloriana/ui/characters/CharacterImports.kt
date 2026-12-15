package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.FileImportStatus
import dev.marzahn.gloriana.logic.characters.ImportFailure.CouldNotSave
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.tasks.ProcessHold
import dev.marzahn.gloriana.logic.tasks.TaskNotice
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import dev.marzahn.gloriana.ui.files.ActiveImports
import dev.marzahn.gloriana.ui.files.ImportLease
import dev.marzahn.gloriana.ui.files.RunningImport
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.messages.MessageAction
import dev.marzahn.gloriana.ui.navigation.PageOpener
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.import_failed_all
import dev.marzahn.gloriana.ui.resources.import_failed_some
import dev.marzahn.gloriana.ui.resources.open
import dev.marzahn.gloriana.ui.resources.snack_failed_one
import dev.marzahn.gloriana.ui.resources.snack_imported
import dev.marzahn.gloriana.ui.resources.snack_imported_one
import dev.marzahn.gloriana.ui.resources.snack_needs_answer
import dev.marzahn.gloriana.ui.resources.snack_timed_out
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.concurrent.Volatile
import kotlin.uuid.Uuid

private class Pick(
  val files: List<PickedFile>,
  val keys: List<Long>,
  val lease: ImportLease,
  val folderId: Uuid? = null,
) {
  val results = arrayOfNulls<FileImportResult>(files.size)

  val names: List<String> get() = files.map { it.name }

  fun failUnfinished() {
    results.indices.filter { results[it] == null }.forEach { results[it] = FileImportResult.Failed(CouldNotSave) }
  }

  val startNotice: TaskNotice.Import
    get() = TaskNotice.Import(TaskProgress(done = 0, of = files.size), needsAnswer = false)
}

private class ImportQueue(first: Pick) {
  private val picks = MutableStateFlow<List<Pick>?>(listOf(first))
  private val mutableNotice = MutableStateFlow(first.startNotice)

  @Volatile
  var task: Job? = null

  val notice: StateFlow<TaskNotice.Import> = mutableNotice.asStateFlow()

  val head: Pick? get() = picks.value?.firstOrNull()

  fun offer(pick: Pick): Boolean {
    if (task?.isCancelled == true) return false
    return picks.getAndUpdate { it?.plus(pick) } != null
  }

  fun fileDone() = mutableNotice.update { it.copy(progress = it.progress.copy(done = it.progress.done + 1)) }

  fun asking(needsAnswer: Boolean) = mutableNotice.update { it.copy(needsAnswer = needsAnswer) }

  fun finishHead(): Pick? =
    picks.updateAndGet { it?.drop(1)?.ifEmpty { null } }?.first()?.also { mutableNotice.value = it.startNotice }

  fun close(): List<Pick> = picks.getAndUpdate { null }.orEmpty()
}

private class ImportQueues(private val launch: (ImportQueue) -> Job) {
  private val current = MutableStateFlow<ImportQueue?>(null)

  fun enqueue(pick: Pick) {
    do {
      val queue = current.value
      if (queue?.offer(pick) == true) return
    } while (!launchReplacing(queue, pick))
  }

  private fun launchReplacing(ended: ImportQueue?, pick: Pick): Boolean {
    val fresh = ImportQueue(pick)
    if (!current.compareAndSet(ended, fresh)) return false
    fresh.task = launch(fresh)
    return true
  }
}

class CharacterImports(
  private val importer: CardImporter,
  private val runner: TaskRunner,
  private val scope: ApplicationScope,
  messages: AppMessages,
  private val log: ProblemLog,
  private val activeImports: ActiveImports,
) {
  private val mutableState = MutableStateFlow(ImportState())
  private val announcer = ImportAnnouncer(messages, importer)
  private val pages = PageOpener<Uuid> { id -> scope.launch { announcer.announceImported(id) } }
  private val pendingAnswer = MutableStateFlow<CompletableDeferred<AlreadyInLibraryAnswer>?>(null)
  private val queues = ImportQueues { queue ->
    runner.launch(queue.notice, onBackgroundTimeOut = { reportCutOff(queue) }) { importAll(queue) }
  }
  private var nextKey = 0L

  val state: StateFlow<ImportState> = mutableState.asStateFlow()

  val backgroundRefused: Flow<Boolean> = combine(mutableState, runner.processHold) { imports, hold ->
    imports.running.isNotEmpty() && hold == ProcessHold.Refused
  }.distinctUntilChanged()

  val otherImportRunning: Flow<Boolean> = activeImports.otherRunning(RunningImport.Characters)

  private val inLibrary: Boolean get() = pages.shown

  suspend fun openPagesWhileShown(open: (Uuid) -> Unit): Nothing = pages.openWhileShown(open)

  fun start(files: List<PickedFile>, folderId: Uuid? = null): Boolean {
    val lease = if (files.isEmpty()) null else activeImports.claim(RunningImport.Characters, reentrant = true)
    if (lease == null) return false
    val keys = files.map { nextKey++ }
    val tiles = files.mapIndexed { index, file ->
      RunningFile(keys[index], file.name, RunningStatus.Waiting, position = index + 1, of = files.size)
    }
    mutableState.update { it.copy(running = it.running + tiles, note = null) }
    queues.enqueue(Pick(files, keys, lease, folderId))
    return true
  }

  fun answer(answer: AlreadyInLibraryAnswer) {
    pendingAnswer.value?.complete(answer)
  }

  fun showQuestion() {
    mutableState.update { state -> state.copy(question = state.question?.copy(showing = true)) }
  }

  fun dismissNote() {
    mutableState.update { it.copy(note = null) }
  }

  private suspend fun importAll(queue: ImportQueue) {
    var pick = queue.head ?: return
    while (true) {
      val importing = pick
      val finished = try {
        failingAs({ cause ->
          log.record("A Character Card import failed; its unfinished files are reported as not saved", cause)
          false
        }) {
          importer.import(
            importing.files,
            { question -> ask(question, importing.keys, queue) },
            { index, status -> onStatus(importing, queue, index, status) },
            importing.folderId,
          )
          true
        }
      } finally {
        importing.lease.release()
      }
      if (!finished) importing.failUnfinished()
      pick = withContext(NonCancellable) {
        report(importing.keys, importOutcome(importing.names, importing.results.toList(), timedOut = false))
        queue.finishHead()
      } ?: return
    }
  }

  private suspend fun reportCutOff(queue: ImportQueue) {
    val cutOff = queue.close()
    cutOff.forEach { it.lease.release() }
    val outcome = importOutcome(cutOff.flatMap { it.names }, cutOff.flatMap { it.results.toList() }, timedOut = true)
    report(cutOff.flatMap { it.keys }, outcome)
  }

  private suspend fun report(keys: List<Long>, outcome: ImportOutcome) {
    mutableState.update { state -> state.copy(running = state.running.filterNot { it.key in keys }) }
    outcome.note?.let { note -> mutableState.update { it.copy(note = it.note.joinedBy(note)) } }
    announcer.announce(outcome, pages)
  }

  private fun onStatus(pick: Pick, queue: ImportQueue, index: Int, status: FileImportStatus) {
    val key = pick.keys[index]
    when (status) {
      FileImportStatus.Waiting -> setStatus(key, RunningStatus.Waiting)
      FileImportStatus.Importing -> setStatus(key, RunningStatus.Importing)
      is FileImportStatus.Done -> {
        pick.results[index] = status.result
        queue.fileDone()
        mutableState.update { state -> state.copy(running = state.running.filterNot { it.key == key }) }
      }
    }
  }

  private fun setStatus(key: Long, status: RunningStatus) {
    mutableState.update { state ->
      state.copy(running = state.running.map { if (it.key == key) it.copy(status = status) else it })
    }
  }

  private suspend fun ask(question: AlreadyInLibrary, keys: List<Long>, queue: ImportQueue): AlreadyInLibraryAnswer {
    val key = mutableState.value.running.firstOrNull { it.key in keys && it.status == RunningStatus.Importing }?.key
    val answer = CompletableDeferred<AlreadyInLibraryAnswer>().also { pendingAnswer.value = it }
    key?.let { setStatus(it, RunningStatus.NeedsAnswer) }
    val showing = inLibrary
    mutableState.update { it.copy(question = PendingQuestion(question, showing)) }
    queue.asking(needsAnswer = true)
    if (!showing) announcer.needsAnswer { openQuestion(it) }
    return try {
      answer.await()
    } finally {
      pendingAnswer.value = null
      mutableState.update { it.copy(question = null) }
      queue.asking(needsAnswer = false)
      key?.let { setStatus(it, RunningStatus.Importing) }
    }
  }
}

fun CharacterImports.openQuestion(navigator: ShellNavigator) {
  navigator.showLibrary(then = ::showQuestion)
}

private class ImportAnnouncer(
  private val messages: AppMessages,
  private val importer: CardImporter,
) {
  suspend fun needsAnswer(openQuestion: (ShellNavigator) -> Unit) {
    messages.show(AppMessage(getString(Res.string.snack_needs_answer), openAction(openQuestion)))
  }

  suspend fun announce(outcome: ImportOutcome, pages: PageOpener<Uuid>) {
    when (outcome) {
      ImportOutcome.NothingImported -> Unit
      is ImportOutcome.TimedOut -> if (!pages.shown) showOpeningLibrary(timedOut(outcome.note))
      is ImportOutcome.Failed -> if (!pages.shown) showOpeningLibrary(failureCount(outcome.note))
      is ImportOutcome.OneImported -> if (!pages.offer(outcome.id)) announceImported(outcome.id)
      is ImportOutcome.SeveralImported ->
        messages.show(AppMessage(getPluralString(Res.plurals.snack_imported, outcome.count, outcome.count)))
    }
  }

  private suspend fun showOpeningLibrary(text: String) {
    messages.show(AppMessage(text, openAction { it.showLibrary() }))
  }

  suspend fun announceImported(id: Uuid) {
    val name = importer.nameOf(id) ?: return
    messages.show(AppMessage(getString(Res.string.snack_imported_one, name), openAction { it.openCharacter(id) }))
  }

  private suspend fun timedOut(note: ImportNote.TimedOut): String =
    getPluralString(Res.plurals.snack_timed_out, note.notImported, note.notImported, note.picked)

  private suspend fun failureCount(note: ImportNote.Failed): String {
    val failed = note.failures.size
    return when {
      note.picked == 1 -> getString(Res.string.snack_failed_one, note.failures.single().name)
      failed == note.picked -> getString(Res.string.import_failed_all, note.picked)
      else -> getPluralString(Res.plurals.import_failed_some, failed, failed, note.picked)
    }
  }

  private suspend fun openAction(perform: (ShellNavigator) -> Unit) = MessageAction(getString(Res.string.open), perform)
}
