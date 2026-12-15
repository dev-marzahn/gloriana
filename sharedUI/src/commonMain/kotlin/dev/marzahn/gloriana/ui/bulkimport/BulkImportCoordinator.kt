package dev.marzahn.gloriana.ui.bulkimport

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.bulkimport.BulkFileFailure
import dev.marzahn.gloriana.logic.bulkimport.BulkImportOutcome
import dev.marzahn.gloriana.logic.bulkimport.BulkImportProblem
import dev.marzahn.gloriana.logic.bulkimport.BulkImportReport
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.BulkImportState
import dev.marzahn.gloriana.logic.bulkimport.BulkImports
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceKind
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.importing.reportOrNull
import dev.marzahn.gloriana.logic.presets.SamplerOffer
import dev.marzahn.gloriana.ui.files.ActiveImports
import dev.marzahn.gloriana.ui.files.ImportLease
import dev.marzahn.gloriana.ui.files.RunningImport
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.messages.MessageAction
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.open
import dev.marzahn.gloriana.ui.resources.snack_bulk_imported
import dev.marzahn.gloriana.ui.resources.snack_bulk_imported_failed
import dev.marzahn.gloriana.ui.resources.snack_bulk_not_imported
import dev.marzahn.gloriana.ui.resources.snack_bulk_timeout
import dev.marzahn.gloriana.ui.resources.snack_needs_answer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

enum class BulkVisibilitySurface {
  Page,
  Library,
}

typealias BulkImportFinished = ImportTaskState.Finished<BulkSourceKind, BulkImportReport, BulkImportProblem>

class BulkOriginView(
  val state: Flow<BulkImportState>,
  val currentState: () -> BulkImportState,
  val samplers: Flow<BulkSamplerQueueState>,
  val currentSamplers: () -> BulkSamplerQueueState,
)

class BulkImportCoordinator(
  private val imports: BulkImports,
  private val activeImports: ActiveImports,
  private val messages: AppMessages,
  connections: ConnectionRepository,
  connectionLookup: ConnectionLookup,
  samplerOffer: SamplerOffer,
  scope: ApplicationScope,
) {
  private val mutableVisibleSurfaces = MutableStateFlow<Set<BulkVisibilitySurface>>(emptySet())
  private val activeLease = MutableStateFlow<ImportLease?>(null)
  private val mutableOrigin = MutableStateFlow(BulkImportOrigin.Library)
  private val mutableLibraryNoteDismissed = MutableStateFlow(false)
  private val mutableLibraryFinished = MutableStateFlow<BulkImportFinished?>(null)
  private val mutableSillyTavernFinished = MutableStateFlow<BulkImportFinished?>(null)
  private val mutableSamplersOwner = MutableStateFlow<BulkImportFinished?>(null)

  internal val samplerQueue = BulkSamplerOfferQueue(connections, connectionLookup, samplerOffer, messages, scope)

  val state: StateFlow<BulkImportState> get() = imports.state

  val origin: StateFlow<BulkImportOrigin> = mutableOrigin.asStateFlow()

  val visibleSurfaces: StateFlow<Set<BulkVisibilitySurface>> = mutableVisibleSurfaces.asStateFlow()

  val libraryNoteDismissed: StateFlow<Boolean> = mutableLibraryNoteDismissed.asStateFlow()

  val libraryFinished: StateFlow<BulkImportFinished?> = mutableLibraryFinished.asStateFlow()

  val sillyTavernFinished: StateFlow<BulkImportFinished?> = mutableSillyTavernFinished.asStateFlow()

  val backgroundRefused: Flow<Boolean> get() = imports.backgroundRefused

  val otherImportRunning: Flow<Boolean> = activeImports.otherRunning(RunningImport.Bulk)

  val anyImportRunning: Flow<Boolean> = activeImports.anyRunning()

  init {
    scope.launch { observeState() }
  }

  fun viewFor(origin: BulkImportOrigin): BulkOriginView = when (origin) {
    BulkImportOrigin.Settings -> originView(
      state = combine(imports.state, mutableSillyTavernFinished, ::settingsStateOf),
      currentState = { settingsStateOf(imports.state.value, mutableSillyTavernFinished.value) },
    )
    BulkImportOrigin.Library -> originView(
      state = combine(imports.state, mutableOrigin, mutableLibraryFinished, ::libraryStateOf),
      currentState = { libraryStateOf(imports.state.value, mutableOrigin.value, mutableLibraryFinished.value) },
    )
  }

  private fun originView(
    state: Flow<BulkImportState>,
    currentState: () -> BulkImportState,
  ): BulkOriginView = BulkOriginView(
    state = state,
    currentState = currentState,
    samplers = combine(state, mutableSamplersOwner, samplerQueue.state, ::ownedSamplers),
    currentSamplers = { ownedSamplers(currentState(), mutableSamplersOwner.value, samplerQueue.currentState) },
  )

  fun start(source: BulkImportSource, origin: BulkImportOrigin): Boolean {
    val lease = activeImports.claim(RunningImport.Bulk, reentrant = false) ?: return false
    val started = imports.start(source) != null
    if (!started) {
      lease.release()
    } else {
      activeLease.value = lease
      mutableOrigin.value = origin
      if (origin == BulkImportOrigin.Library) {
        mutableLibraryNoteDismissed.value = false
      }
      mutableSamplersOwner.value = null
      samplerQueue.clear()
    }
    return started
  }

  fun answer(answer: AlreadyInLibraryAnswer) {
    imports.answer(answer)
  }

  fun dismissLibraryNote() {
    mutableLibraryNoteDismissed.value = true
  }

  fun setVisible(surface: BulkVisibilitySurface, shown: Boolean) {
    mutableVisibleSurfaces.update { current ->
      if (shown) current + surface else current - surface
    }
    if (surface == BulkVisibilitySurface.Page) {
      samplerQueue.onPageShown(shown)
    }
  }

  fun openCurrent(navigator: ShellNavigator) {
    navigator.openBulkImport(mutableOrigin.value)
  }

  private fun releaseLease() {
    activeLease.value?.release()
    activeLease.value = null
  }

  private suspend fun observeState() {
    var wasRunning = false
    var askedQuestion: AlreadyInLibrary? = null
    imports.state.collect { current ->
      when (current) {
        ImportTaskState.Idle -> {
          releaseLease()
          mutableSamplersOwner.value = null
          samplerQueue.clear()
          wasRunning = false
          askedQuestion = null
        }
        is ImportTaskState.Running -> {
          wasRunning = true
          val question = current.question
          val isNewQuestion = question != null && question != askedQuestion
          val surfaces = mutableVisibleSurfaces.value
          val shownHere = BulkVisibilitySurface.Page in surfaces ||
            (mutableOrigin.value == BulkImportOrigin.Library && BulkVisibilitySurface.Library in surfaces)
          if (isNewQuestion && !shownHere) {
            messages.showNeedsAnswer(mutableOrigin.value)
          }
          askedQuestion = question
        }
        is ImportTaskState.Finished -> {
          releaseLease()
          if (current.meta == BulkSourceKind.SillyTavernDataFolder) {
            mutableSillyTavernFinished.value = current
          }
          if (mutableOrigin.value == BulkImportOrigin.Library) {
            mutableLibraryFinished.value = current
          }
          if (wasRunning) onFinished(current)
          wasRunning = false
          askedQuestion = null
        }
      }
    }
  }

  private suspend fun onFinished(finished: BulkImportFinished) {
    val offers = finished.outcome.reportOrNull()?.samplerOffers.orEmpty()
    if (offers.isNotEmpty()) {
      mutableSamplersOwner.value = finished
      samplerQueue.enqueue(offers)
    }
    if (BulkVisibilitySurface.Page !in mutableVisibleSurfaces.value) {
      messages.showBulkFinished(finished.sourceName, finished.outcome, mutableOrigin.value)
    }
  }
}

private fun ownedSamplers(
  shown: BulkImportState,
  owner: BulkImportFinished?,
  samplers: BulkSamplerQueueState,
): BulkSamplerQueueState = if (owner != null && shown === owner) samplers else BulkSamplerQueueState()

private fun settingsStateOf(
  current: BulkImportState,
  finished: BulkImportFinished?,
): BulkImportState = when {
  current is ImportTaskState.Running && current.meta == BulkSourceKind.SillyTavernDataFolder -> current
  else -> finished ?: ImportTaskState.Idle
}

private fun libraryStateOf(
  current: BulkImportState,
  activeOrigin: BulkImportOrigin,
  finished: BulkImportFinished?,
): BulkImportState = when {
  current is ImportTaskState.Running && activeOrigin == BulkImportOrigin.Library -> current
  else -> finished ?: ImportTaskState.Idle
}

private suspend fun AppMessages.showNeedsAnswer(origin: BulkImportOrigin) {
  show(
    AppMessage(
      getString(Res.string.snack_needs_answer),
      MessageAction(getString(Res.string.open)) { it.openBulkImport(origin) },
    ),
  )
}

private suspend fun AppMessages.showBulkFinished(
  sourceName: String,
  outcome: BulkImportOutcome,
  origin: BulkImportOrigin,
) {
  val text = when (outcome) {
    is ImportOutcome.Completed -> {
      val failed = outcome.report.failed.size
      if (failed > 0) {
        getPluralString(Res.plurals.snack_bulk_imported_failed, failed, sourceName, failed)
      } else {
        val imported = outcome.report.imported.size
        getPluralString(Res.plurals.snack_bulk_imported, imported, sourceName, imported)
      }
    }
    is ImportOutcome.Cut -> {
      val notImported = outcome.report.failed.count { it.reason == BulkFileFailure.BackgroundTimeRanOut }
      getPluralString(Res.plurals.snack_bulk_timeout, notImported, notImported)
    }
    is ImportOutcome.Failed -> getString(Res.string.snack_bulk_not_imported, sourceName)
  }
  show(
    AppMessage(text, MessageAction(getString(Res.string.open)) { it.openBulkImport(origin) }),
  )
}
