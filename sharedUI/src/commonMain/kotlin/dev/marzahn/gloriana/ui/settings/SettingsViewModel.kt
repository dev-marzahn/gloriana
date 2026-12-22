package dev.marzahn.gloriana.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.bulkimport.BulkImportSource
import dev.marzahn.gloriana.logic.bulkimport.BulkSourceKind
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.SecretsState
import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.logic.connection.countHolding
import dev.marzahn.gloriana.logic.connection.secretChecks
import dev.marzahn.gloriana.logic.connection.secretsState
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.logic.keys.KeyFindings
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.keys.KeysOpening
import dev.marzahn.gloriana.logic.keys.VaultState
import dev.marzahn.gloriana.logic.settings.Appearance
import dev.marzahn.gloriana.logic.settings.AppearanceFailure
import dev.marzahn.gloriana.logic.settings.Appearances
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.settings.JavaScriptLevelFailure
import dev.marzahn.gloriana.logic.settings.JavaScriptLevels
import dev.marzahn.gloriana.logic.settings.StartTab
import dev.marzahn.gloriana.logic.settings.StartTabFailure
import dev.marzahn.gloriana.logic.settings.StartTabs
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButtons
import dev.marzahn.gloriana.logic.importing.ImportTaskState
import dev.marzahn.gloriana.logic.importing.reportOrNull
import dev.marzahn.gloriana.ui.bulkimport.BulkImportCoordinator
import dev.marzahn.gloriana.ui.bulkimport.BulkImportOrigin
import dev.marzahn.gloriana.ui.components.markedDefaultId
import dev.marzahn.gloriana.ui.connections.ConnectionCommands
import dev.marzahn.gloriana.ui.connections.ConnectionSessions
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.UnlockFlow
import dev.marzahn.gloriana.ui.connections.UnlockPrompt
import dev.marzahn.gloriana.ui.connections.UnlockPromptSlot
import dev.marzahn.gloriana.ui.connections.WriteFailure
import dev.marzahn.gloriana.ui.connections.failure
import dev.marzahn.gloriana.ui.lists.DefaultedListing
import dev.marzahn.gloriana.ui.lists.Deleted
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowAction
import dev.marzahn.gloriana.ui.lists.UserOrderMoves
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.isAllowedOrFalse
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_keys_erased
import dev.marzahn.gloriana.ui.settings.tavo.TavoImportCoordinator
import dev.marzahn.gloriana.ui.state.WhileCollected
import dev.marzahn.gloriana.ui.state.updateAndClaim
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

data class ConnectionRowState(
  val connection: Connection,
  val isDefault: Boolean,
  val showDefaultMark: Boolean,
  val secrets: SecretsState,
  val summaries: SummariesOnDelete,
) {
  val id: Uuid get() = connection.id

  val name: String get() = connection.fields.name
}

sealed interface ConnectionsList {
  data object Loading : ConnectionsList

  data object CouldNotLoad : ConnectionsList

  data class Loaded(val rows: List<ConnectionRowState>) : ConnectionsList
}

internal sealed interface StartOverStep {
  data object Idle : StartOverStep

  data object Confirming : StartOverStep

  data class Erasing(val holding: Int?) : StartOverStep

  data class Failed(val failure: WriteFailure) : StartOverStep
}

sealed interface KeysNote {
  data object None : KeysNote

  data class Unreadable(val holding: Int) : KeysNote

  data object UnreadableWhileTheListCantLoad : KeysNote

  data class StartOverFailed(val failure: WriteFailure, val holding: Int?) : KeysNote
}

data class StartOverSheet(val holding: Int?, val erasing: Boolean)

sealed interface ImportRowState {
  data object Idle : ImportRowState

  data object Disabled : ImportRowState

  data object Reading : ImportRowState

  data class Running(val done: Int, val of: Int) : ImportRowState

  data class Finished(val imported: Int, val skipped: Int, val failed: Int) : ImportRowState

  data object FinishedFailed : ImportRowState
}

data class SettingsState(
  val connections: ConnectionsList = ConnectionsList.Loading,
  val showsPassphrase: Boolean = false,
  val holding: Int? = null,
  val keys: KeysNote = KeysNote.None,
  val locked: List<String> = emptyList(),
  val unlock: UnlockPrompt? = null,
  val startOver: StartOverSheet? = null,
  val rowWork: Map<Uuid, ItemWork> = emptyMap(),
  val focus: ListFocus = ListFocus.None,
  val loadsImages: Boolean = false,
  val appearance: Appearance = Appearance.Default,
  val appearanceChoice: ChoiceSheetState<AppearanceFailure>? = null,
  val javaScriptLevel: JavaScriptLevel = JavaScriptLevel.Off,
  val javaScriptGateBlocked: Boolean = false,
  val javaScriptChoice: ChoiceSheetState<JavaScriptLevelFailure>? = null,
  val shortcutButtons: Int? = null,
  val startTab: StartTab = StartTab.Default,
  val startTabChoice: ChoiceSheetState<StartTabFailure>? = null,
  val sillyTavernImport: ImportRowState = ImportRowState.Idle,
  val tavoImport: ImportRowState = ImportRowState.Idle,
)

sealed interface ListFocus {
  data object None : ListFocus

  data class Row(val index: Int) : ListFocus
}

sealed interface SettingsIntent {
  data object Retry : SettingsIntent

  data class Row(val action: RowAction) : SettingsIntent

  data object AskToStartOver : SettingsIntent

  data object CancelStartOver : SettingsIntent

  data object ConfirmStartOver : SettingsIntent

  data object AskToUnlock : SettingsIntent

  data class Passphrase(val intent: PassphraseIntent) : SettingsIntent

  data object Focused : SettingsIntent

  data class LoadImages(val allowed: Boolean) : SettingsIntent

  data class AppearanceSheet(val intent: ChoiceSheetIntent<Appearance>) : SettingsIntent

  data class JavaScriptSheet(val intent: ChoiceSheetIntent<JavaScriptLevel>) : SettingsIntent

  data class StartTabSheet(val intent: ChoiceSheetIntent<StartTab>) : SettingsIntent

  data class StartTavoImport(val file: PickedFile) : SettingsIntent
}

private data class SettingsSession(
  val startOver: StartOverStep = StartOverStep.Idle,
  val unlock: UnlockPrompt? = null,
  val focusFirstRow: Boolean = false,
  val javaScriptGateBlocked: Boolean = false,
)

class SettingsViewModel(
  private val repository: ConnectionRepository,
  private val lookup: ConnectionLookup,
  private val vault: KeyVault,
  private val commands: ConnectionCommands,
  sessions: ConnectionSessions,
  private val messages: AppMessages,
  private val images: ImageLoading,
  private val appearances: Appearances,
  private val javaScriptLevels: JavaScriptLevels,
  private val javaScriptGate: JavaScriptGate,
  private val startTabs: StartTabs,
  shortcuts: ShortcutButtons,
  private val tavoImport: TavoImportCoordinator,
  private val bulkImport: BulkImportCoordinator,
) : ViewModel() {
  private val session = MutableStateFlow(SettingsSession())

  val moves = UserOrderMoves(viewModelScope, repository.order, repository.connections(), Connection::id)

  private val source = DefaultedListing(moves, lookup.default(), sessions.storedWork.rowWork)

  private val appearanceController = SingleChoiceController(
    scope = viewModelScope,
    current = { state.value.appearance },
    save = appearances::choose,
  )

  private val startTabController = SingleChoiceController(
    scope = viewModelScope,
    current = { state.value.startTab },
    save = startTabs::choose,
    onSaved = { choice -> messages.show(AppMessage(getString(choice.savedMessage))) },
  )

  private val javaScriptController = SingleChoiceController(
    scope = viewModelScope,
    current = { state.value.javaScriptLevel },
    save = javaScriptLevels::choose,
  )

  private val listed = combine(source.listing, repository.summaryConnectionUse(), ::Pair)

  val state: StateFlow<SettingsState> =
    combine(listed, vault.state, vault.findings, session, commands.deletions.latest) { (loaded, summaryUse),
                                                                                      vaultState, findings,
                                                                                      current, deleted ->
      val list = when (loaded) {
        Listing.Loading -> ConnectionsList.Loading
        Listing.CouldNotLoad -> ConnectionsList.CouldNotLoad
        is Listing.Loaded -> {
          val markedDefaultId = loaded.items.markedDefaultId(loaded.defaultId, Connection::id) { it.fields.name }
          ConnectionsList.Loaded(
            loaded.items.map { connection ->
              val secrets = connection.secretsState(vaultState, findings)
              val summaries = summaryUse.onDelete(connection.id)
              ConnectionRowState(
                connection,
                isDefault = connection.id == loaded.defaultId,
                showDefaultMark = connection.id == markedDefaultId,
                secrets = secrets,
                summaries = summaries,
              )
            },
          )
        }
      }
      val holding = list.holding(findings)
      SettingsState(
        connections = list,
        showsPassphrase = vaultState.hasPassphrase,
        holding = holding,
        keys = keysNote(holding, vaultState, current.startOver),
        locked = list.lockedNames(),
        unlock = current.unlock,
        startOver = current.startOver.sheet(holding),
        rowWork = (loaded as? Listing.Loaded)?.work.orEmpty(),
        focus = focus(list, deleted, current.focusFirstRow),
        javaScriptGateBlocked = current.javaScriptGateBlocked,
      )
    }.combine(images.allowed) { shown, allowed -> shown.copy(loadsImages = allowed) }
      .combine(appearances.choice.fallingBackTo(Appearance.Default)) { shown, choice ->
        shown.copy(appearance = choice)
      }
      .combine(appearanceController.sheet) { shown, sheet -> shown.copy(appearanceChoice = sheet) }
      .combine(javaScriptLevels.level.fallingBackTo(JavaScriptLevel.Off)) { shown, level ->
        shown.copy(javaScriptLevel = level)
      }
      .combine(javaScriptController.sheet) { shown, sheet -> shown.copy(javaScriptChoice = sheet) }
      .combine(shortcuts.count()) { shown, count -> shown.copy(shortcutButtons = count) }
      .combine(startTabs.choice.fallingBackTo(StartTab.Default)) { shown, choice -> shown.copy(startTab = choice) }
      .combine(startTabController.sheet) { shown, sheet -> shown.copy(startTabChoice = sheet) }
      .combine(tavoImport.rowState()) { shown, row -> shown.copy(tavoImport = row) }
      .combine(bulkImport.sillyTavernRowState()) { shown, row -> shown.copy(sillyTavernImport = row) }
      .stateIn(viewModelScope, WhileCollected, SettingsState())

  private val unlocking = UnlockFlow(
    vault,
    { state.value.holding },
    viewModelScope,
    object : UnlockPromptSlot {
      override val prompt: UnlockPrompt? get() = session.value.unlock

      override fun show(prompt: UnlockPrompt?) = session.update { it.copy(unlock = prompt) }
    },
  )

  init {
    viewModelScope.launch { vault.prepare(KeysOpening.IfStored) }
    viewModelScope.launch {
      val allowed = javaScriptGate.isAllowedOrFalse()
      session.update { it.copy(javaScriptGateBlocked = !allowed) }
    }
    viewModelScope.launch {
      state.collect { shown -> if (shown.connections !is ConnectionsList.Loaded) closeStartOverQuestion() }
    }
    viewModelScope.launch { vault.secretChecks(repository.connections().fallingBackTo(emptyList())).collect() }
  }

  fun on(intent: SettingsIntent) {
    when (intent) {
      SettingsIntent.Retry -> source.retry()
      is SettingsIntent.Row -> commands.onStored.on(intent.action)
      SettingsIntent.AskToStartOver -> startOver(StartOverStep.Confirming)
      SettingsIntent.CancelStartOver -> startOver(StartOverStep.Idle)
      SettingsIntent.ConfirmStartOver -> confirmStartOver()
      SettingsIntent.AskToUnlock -> askToUnlock()
      is SettingsIntent.Passphrase -> unlocking.on(intent.intent) {}
      SettingsIntent.Focused -> onFocused()
      is SettingsIntent.LoadImages -> viewModelScope.launch { images.allow(intent.allowed) }
      is SettingsIntent.AppearanceSheet -> appearanceController.on(intent.intent)
      is SettingsIntent.JavaScriptSheet -> javaScriptController.on(intent.intent)
      is SettingsIntent.StartTabSheet -> startTabController.on(intent.intent)
      is SettingsIntent.StartTavoImport -> tavoImport.start(intent.file)
    }
  }

  fun startSillyTavernImport(folder: PickedFolder): Boolean =
    bulkImport.start(BulkImportSource.SillyTavernDataFolder(folder), BulkImportOrigin.Settings)

  fun onSettingsShown(shown: Boolean) {
    tavoImport.onSettingsShown(shown)
  }

  private fun askToUnlock() = unlocking.open { prompt ->
    session.update { current -> if (current.unlock == null) current.copy(unlock = prompt) else current }
  }

  private fun onFocused() {
    commands.deletions.latest.value?.let(commands.deletions::handled)
    session.update { it.copy(focusFirstRow = false) }
  }

  private fun startOver(step: StartOverStep) = session.update { it.copy(startOver = step) }

  private fun closeStartOverQuestion() = session.update { current ->
    if (current.startOver is StartOverStep.Confirming) current.copy(startOver = StartOverStep.Idle) else current
  }

  private fun confirmStartOver() {
    val holding = state.value.holding
    session.updateAndClaim { current ->
      if (current.startOver == StartOverStep.Confirming) {
        current.copy(startOver = StartOverStep.Erasing(holding)) to Unit
      } else {
        current to null
      }
    } ?: return
    viewModelScope.launch {
      when (val failure = vault.replaceDeviceKeyset().failure()) {
        null -> keysErased()
        WriteFailure.NothingChanged -> startOver(StartOverStep.Failed(failure))
        WriteFailure.KeysErased ->
          if (vault.prepare() == VaultState.Unlocked) keysErased() else startOver(StartOverStep.Failed(failure))
      }
    }
  }

  private suspend fun keysErased() {
    session.update { it.copy(startOver = StartOverStep.Idle, focusFirstRow = true) }
    messages.show(AppMessage(getString(Res.string.snack_keys_erased)))
  }
}

private fun ShortcutButtons.count(): Flow<Int?> =
  buttons.map<List<ShortcutButton>, Int?> { it.size }.onStart { emit(null) }.fallingBackTo(null)

private fun TavoImportCoordinator.rowState(): Flow<ImportRowState> =
  combine(state, otherImportRunning) { current, otherRunning ->
    when (current) {
      ImportTaskState.Idle -> if (otherRunning) ImportRowState.Disabled else ImportRowState.Idle
      is ImportTaskState.Running -> if (current.reading || current.progress.of == 0) {
        ImportRowState.Reading
      } else {
        ImportRowState.Running(current.progress.done, current.progress.of)
      }
      is ImportTaskState.Finished -> when (val report = current.outcome.reportOrNull()) {
        null -> ImportRowState.FinishedFailed
        else -> ImportRowState.Finished(report.imported.size, report.skipped.size, report.failed.size)
      }
    }
  }

private fun BulkImportCoordinator.sillyTavernRowState(): Flow<ImportRowState> =
  combine(state, sillyTavernFinished, otherImportRunning) { current, last, otherRunning ->
    when {
      current is ImportTaskState.Running && current.meta == BulkSourceKind.SillyTavernDataFolder -> {
        if (current.reading || current.progress.of == 0) {
          ImportRowState.Reading
        } else {
          ImportRowState.Running(current.progress.done, current.progress.of)
        }
      }
      otherRunning || current is ImportTaskState.Running -> ImportRowState.Disabled
      last != null -> when (val report = last.outcome.reportOrNull()) {
        null -> ImportRowState.FinishedFailed
        else -> ImportRowState.Finished(report.imported.size, report.skipped.size, report.failed.size)
      }
      else -> ImportRowState.Idle
    }
  }

private fun ConnectionsList.holding(findings: KeyFindings): Int? = when (this) {
  is ConnectionsList.Loaded -> findings.countHolding(rows.map { it.connection })
  ConnectionsList.Loading, ConnectionsList.CouldNotLoad -> null
}

private fun ConnectionsList.lockedNames(): List<String> = when (this) {
  is ConnectionsList.Loaded -> rows.filter { it.secrets is SecretsState.Locked }.map { it.connection.fields.name }
  ConnectionsList.Loading, ConnectionsList.CouldNotLoad -> emptyList()
}

internal fun keysNote(holding: Int?, vault: VaultState, step: StartOverStep): KeysNote = when {
  step is StartOverStep.Failed -> KeysNote.StartOverFailed(step.failure, holding)
  !vault.needsStartingOver -> KeysNote.None
  holding == null -> KeysNote.UnreadableWhileTheListCantLoad
  else -> KeysNote.Unreadable(holding)
}

private fun StartOverStep.sheet(holdingNow: Int?): StartOverSheet? = when (this) {
  StartOverStep.Confirming -> StartOverSheet(holdingNow, erasing = false)
  is StartOverStep.Erasing -> StartOverSheet(holding, erasing = true)
  StartOverStep.Idle, is StartOverStep.Failed -> null
}

private fun focus(list: ConnectionsList, deleted: Deleted?, focusFirstRow: Boolean): ListFocus {
  val rows = when (list) {
    is ConnectionsList.Loaded -> list.rows
    ConnectionsList.Loading, ConnectionsList.CouldNotLoad -> return ListFocus.None
  }
  return when {
    deleted != null && deleted.isGoneFrom(rows.map { it.id }) -> ListFocus.Row(deleted.index)
    focusFirstRow -> ListFocus.Row(0)
    else -> ListFocus.None
  }
}
