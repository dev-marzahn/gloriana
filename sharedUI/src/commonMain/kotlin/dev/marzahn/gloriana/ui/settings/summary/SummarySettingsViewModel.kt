package dev.marzahn.gloriana.ui.settings.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.summary.SummaryConnection
import dev.marzahn.gloriana.logic.summary.SummarySettings
import dev.marzahn.gloriana.logic.summary.SummarySettingsSave
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.ui.chats.PickerItem
import dev.marzahn.gloriana.ui.components.markedDefaultId
import dev.marzahn.gloriana.ui.connections.hostOf
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.joined_by_dot
import dev.marzahn.gloriana.ui.resources.snack_summary_settings_saved
import dev.marzahn.gloriana.ui.state.OutlivesItsPage
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.SaveStart
import dev.marzahn.gloriana.ui.state.StateCell
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import dev.marzahn.gloriana.ui.state.WhileCollected
import dev.marzahn.gloriana.ui.state.alongside
import dev.marzahn.gloriana.ui.state.update
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

internal data class SummarySettingsRead(
  val settings: SummarySettings,
  val connections: List<PickerItem>,
)

sealed interface SummarySettingsState {
  data object Loading : SummarySettingsState

  data object CouldNotLoad : SummarySettingsState

  data class Shown(
    val unsaved: UnsavedCopy<SummarySettingsDraft>,
    val connections: List<PickerItem> = emptyList(),
    val errors: Map<SummaryField, SummaryFieldError> = emptyMap(),
    val note: SaveFailure? = null,
  ) : SummarySettingsState {
    val canSave: Boolean get() = unsaved.canSave

    val canUseDefaults: Boolean get() = !unsaved.draft.sameAs(SummarySettingsDraft.Defaults)
  }
}

internal sealed interface SummarySettingsSession : OutlivesItsPage<SummarySettingsSession> {
  val kept: SummarySettingsState.Shown?
  val state: SummarySettingsState

  data class Loading(override val kept: SummarySettingsState.Shown? = null) : SummarySettingsSession {
    override val state: SummarySettingsState get() = SummarySettingsState.Loading
  }

  data class Failed(override val kept: SummarySettingsState.Shown? = null) : SummarySettingsSession {
    override val state: SummarySettingsState get() = SummarySettingsState.CouldNotLoad
  }

  data class Read(val page: SummarySettingsState.Shown) : SummarySettingsSession {
    override val kept: SummarySettingsState.Shown get() = page

    override val state: SummarySettingsState get() = page
  }

  fun withStored(stored: StoredValue<SummarySettingsRead>): SummarySettingsSession = when (stored) {
    StoredValue.Loading -> Loading(kept)
    StoredValue.CouldNotLoad -> Failed(kept)
    is StoredValue.Found -> {
      val draft = SummarySettingsDraft.of(stored.value.settings)
      val shown = kept ?: SummarySettingsState.Shown(
        UnsavedCopy.of(draft, SummarySettingsDraft::sameAs),
        stored.value.connections,
      )
      Read(
        shown.copy(
          unsaved = shown.unsaved.storedNow(draft),
          connections = stored.value.connections,
        ),
      )
    }
  }

  fun withPage(change: (SummarySettingsState.Shown) -> SummarySettingsState.Shown): SummarySettingsSession =
    when (this) {
      is Loading -> Loading(kept?.let(change))
      is Failed -> Failed(kept?.let(change))
      is Read -> Read(change(page))
    }

  fun withNote(note: SaveFailure?) = withPage { it.copy(note = note) }

  override val isSaving: Boolean get() = kept?.unsaved?.isSaving == true

  override val holdsWhatThePageShouldGetBack: Boolean
    get() = kept?.run { unsaved.isSaving || unsaved.hasChanges || note != null || errors.isNotEmpty() } == true

  override fun withoutWhatOnlyThePageShows() = this
}

internal fun summarySettingsSaves(cell: StateCell<SummarySettingsSession>) =
  UnsavedSaves(cell, { it.kept?.unsaved }) { current, unsaved -> current.withPage { it.copy(unsaved = unsaved) } }

internal fun UnsavedSaves<SummarySettingsSession, SummarySettingsDraft>.startSave() = startUnless(
  ready = { current, _ -> current is SummarySettingsSession.Read && current.page.canSave },
  refusal = { draft -> (draft.parse() as? ParsedSummary.Invalid)?.errors },
  refused = { current, errors -> current.withPage { it.copy(errors = errors) } },
  started = { it.withNote(null) },
)

class SummarySettingsViewModel(
  private val store: SummarySettingsStore,
  private val connections: ConnectionRepository,
  private val connectionLookup: ConnectionLookup,
  private val messages: AppMessages,
  private val outlivingPage: ApplicationScope,
  private val sessions: SummarySettingsSessions,
) : ViewModel() {
  private val page = sessions.pageOpened()
  private val session = page.session
  private val reads = StoredReads.values<SummarySettingsRead>()
  private val focusChannel = Channel<SummaryField>(Channel.BUFFERED)
  private val saves = summarySettingsSaves(session)

  private val following = reads.follow(key = Unit) { observeSummarySettings(store, connections, connectionLookup) }
    .onEach { read -> session.update { it.withStored(read) } }

  val state: StateFlow<SummarySettingsState> = session.values.map { it.state }
    .alongside(following)
    .stateIn(viewModelScope, WhileCollected, SummarySettingsState.Loading)

  val focusRequests: Flow<SummaryField> = focusChannel.receiveAsFlow()

  override fun onCleared() = page.close()

  fun retry() = reads.retry()

  fun editText(field: SummaryField.Text, text: String) = update { shown ->
    val nextUnsaved = shown.unsaved.edited(SummaryEdit.SetText(field, text))
    val remainingErrors = if (shown.errors.isEmpty()) {
      emptyMap()
    } else {
      val parsedErrors = (nextUnsaved.draft.parse() as? ParsedSummary.Invalid)?.errors.orEmpty()
      val keptTextErrors = parsedErrors.filterKeys { it in shown.errors && it != field }
      val keptConnectionError = shown.errors.filterKeys { it == SummaryField.Connection }
      keptConnectionError + keptTextErrors
    }
    shown.copy(unsaved = nextUnsaved, errors = remainingErrors, note = null)
  }

  fun pickConnection(connection: SummaryConnection) = update { shown ->
    shown.copy(
      unsaved = shown.unsaved.edited(SummaryEdit.SetConnection(connection)),
      errors = shown.errors - SummaryField.Connection,
      note = null,
    )
  }

  fun useDefaults() = update { shown ->
    shown.copy(
      unsaved = shown.unsaved.edited(SummaryEdit.UseDefaults),
      errors = emptyMap(),
      note = null,
    )
  }

  fun discard() = update { it.copy(unsaved = it.unsaved.discarded(), errors = emptyMap(), note = null) }

  fun save() {
    when (val start = saves.startSave()) {
      is SaveStart.Started -> outlivingPage.launch { write(start.draft) }
      is SaveStart.Refused -> focusFirst(start.reason)
      null -> Unit
    }
  }

  private fun update(change: (SummarySettingsState.Shown) -> SummarySettingsState.Shown) =
    session.update { it.withPage(change) }

  private suspend fun write(draft: SummarySettingsDraft) {
    val settings = when (val parsed = draft.parse()) {
      is ParsedSummary.Valid -> parsed.settings
      is ParsedSummary.Invalid -> {
        saves.notSaved()
        refuse(parsed.errors)
        return
      }
    }
    when (val result = store.save(settings)) {
      SummarySettingsSave.Saved -> {
        saves.saved(SummarySettingsDraft.of(settings))
        messages.show(AppMessage(getString(Res.string.snack_summary_settings_saved)))
      }
      is SummarySettingsSave.Refused -> {
        saves.notSaved()
        val validLayerSize = settings.layerSize.takeIf { it in SummarySettings.LAYER_SIZE_RANGE }
        refuse(result.problems.toFieldErrors(validLayerSize))
      }
      SummarySettingsSave.StorageFull -> saves.notSaved { it.withNote(SaveFailure.Storage) }
      SummarySettingsSave.Failed -> saves.notSaved { it.withNote(SaveFailure.Other) }
    }
  }

  private fun refuse(errors: Map<SummaryField, SummaryFieldError>) {
    update { it.copy(errors = errors) }
    focusFirst(errors)
  }

  private fun focusFirst(errors: Map<SummaryField, SummaryFieldError>) {
    SummaryField.focusOrder.firstOrNull { it in errors }?.let { focusChannel.trySend(it) }
  }
}

private fun observeSummarySettings(
  store: SummarySettingsStore,
  connections: ConnectionRepository,
  connectionLookup: ConnectionLookup,
): Flow<SummarySettingsRead> {
  val connectionItems = combine(connections.connections(), connectionLookup.default(), ::Pair)
    .map { (all, defaultId) ->
      val markedDefaultId = all.markedDefaultId(defaultId, Connection::id) { it.fields.name }
      all.map { it.toPickerItem(markedDefaultId) }
    }
  return combine(store.observe(), connectionItems, ::SummarySettingsRead)
}

private suspend fun Connection.toPickerItem(markedDefaultId: Uuid?): PickerItem = PickerItem(
  id = id,
  name = fields.name,
  line = getString(Res.string.joined_by_dot, fields.model, hostOf(fields.baseUrl)),
  showDefaultMark = id == markedDefaultId,
)
