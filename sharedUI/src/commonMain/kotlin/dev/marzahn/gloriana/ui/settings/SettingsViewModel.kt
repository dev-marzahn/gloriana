package dev.marzahn.gloriana.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.bulkimport.PickedFolder
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.SecretsState
import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.logic.connection.countHolding
import dev.marzahn.gloriana.logic.connection.secretChecks
import dev.marzahn.gloriana.logic.connection.secretsState
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.keys.KeyFindings
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.keys.KeysOpening
import dev.marzahn.gloriana.logic.keys.VaultState
import dev.marzahn.gloriana.ui.components.markedDefaultId
import dev.marzahn.gloriana.ui.connections.ConnectionCommands
import dev.marzahn.gloriana.ui.connections.ConnectionReads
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
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_keys_erased
import dev.marzahn.gloriana.ui.state.WhileCollected
import dev.marzahn.gloriana.ui.state.updateAndClaim
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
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

data class ShownKeys(
  val showsPassphrase: Boolean = false,
  val holding: Int? = null,
  val note: KeysNote = KeysNote.None,
  val locked: List<String> = emptyList(),
  val unlock: UnlockPrompt? = null,
  val startOver: StartOverSheet? = null,
)

data class SettingsState(
  val connections: ConnectionsList = ConnectionsList.Loading,
  val rowWork: Map<Uuid, ItemWork> = emptyMap(),
  val focus: ListFocus = ListFocus.None,
  val keys: ShownKeys = ShownKeys(),
  val preferences: ShownPreferences = ShownPreferences(),
  val imports: ImportRows = ImportRows(),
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

  data class StartTavoImport(val file: PickedFile) : SettingsIntent
}

private data class SettingsSession(
  val startOver: StartOverStep = StartOverStep.Idle,
  val unlock: UnlockPrompt? = null,
  val focusFirstRow: Boolean = false,
)

class SettingsViewModel(
  private val reads: ConnectionReads,
  private val vault: KeyVault,
  private val commands: ConnectionCommands,
  private val messages: AppMessages,
  private val preferences: SettingsPreferences,
  private val imports: SettingsImports,
) : ViewModel() {
  private val session = MutableStateFlow(SettingsSession())

  val moves = commands.moves(viewModelScope)

  private val source = DefaultedListing(moves, reads.defaultId(), commands.rowWork)

  private val listed = combine(source.listing, reads.summaryUse(), ::Pair)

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
      SettingsState(
        connections = list,
        rowWork = (loaded as? Listing.Loaded)?.work.orEmpty(),
        focus = focus(list, deleted, current.focusFirstRow),
        keys = current.shownKeys(list, vaultState, findings),
      )
    }.combine(preferences.shown) { shown, chosen -> shown.copy(preferences = chosen) }
      .combine(imports.rows) { shown, rows -> shown.copy(imports = rows) }
      .stateIn(viewModelScope, WhileCollected, SettingsState())

  private val unlocking = UnlockFlow(
    vault,
    { state.value.keys.holding },
    viewModelScope,
    object : UnlockPromptSlot {
      override val prompt: UnlockPrompt? get() = session.value.unlock

      override fun show(prompt: UnlockPrompt?) = session.update { it.copy(unlock = prompt) }
    },
  )

  init {
    viewModelScope.launch { vault.prepare(KeysOpening.IfStored) }
    viewModelScope.launch {
      state.collect { shown -> if (shown.connections !is ConnectionsList.Loaded) closeStartOverQuestion() }
    }
    viewModelScope.launch { vault.secretChecks(reads.all().fallingBackTo(emptyList())).collect() }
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
      is PreferenceIntent -> viewModelScope.launch { preferences.on(intent, ::confirm) }
      is SettingsIntent.StartTavoImport -> imports.startTavo(intent.file)
    }
  }

  fun startSillyTavernImport(folder: PickedFolder): Boolean = imports.startSillyTavern(folder)

  fun onSettingsShown(shown: Boolean) = imports.onSettingsShown(shown)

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
    val holding = state.value.keys.holding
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
    confirm(Res.string.snack_keys_erased)
  }

  private suspend fun confirm(text: StringResource) = messages.show(AppMessage(getString(text)))
}

private fun SettingsSession.shownKeys(list: ConnectionsList, vault: VaultState, findings: KeyFindings): ShownKeys {
  val holding = list.holding(findings)
  return ShownKeys(
    showsPassphrase = vault.hasPassphrase,
    holding = holding,
    note = keysNote(holding, vault, startOver),
    locked = list.lockedNames(),
    unlock = unlock,
    startOver = startOver.sheet(holding),
  )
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
