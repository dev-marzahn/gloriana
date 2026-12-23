package dev.marzahn.gloriana.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.ui.chats.PickerItem
import dev.marzahn.gloriana.ui.chats.connectionPickerItems
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.state.OutlivesItsPage
import dev.marzahn.gloriana.ui.state.PageHold
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.SaveStart
import dev.marzahn.gloriana.ui.state.StateCell
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import dev.marzahn.gloriana.ui.state.WhileCollected
import dev.marzahn.gloriana.ui.state.alongside
import dev.marzahn.gloriana.ui.state.asCell
import dev.marzahn.gloriana.ui.state.part
import dev.marzahn.gloriana.ui.state.update
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

internal data class ConnectionSettingsRead<T>(
  val settings: T,
  val connections: List<PickerItem>,
)

interface SettingsPageContent<D : Any, Self : SettingsPageContent<D, Self>> {
  val unsaved: UnsavedCopy<D>
  val note: SaveFailure?
  val hasErrors: Boolean

  val canSave: Boolean get() = unsaved.canSave

  fun withUnsaved(unsaved: UnsavedCopy<D>): Self

  fun withNote(note: SaveFailure?): Self
}

interface ConnectionSettingsPageContent<D : Any, E : Any, Self : ConnectionSettingsPageContent<D, E, Self>> :
  SettingsPageContent<D, Self> {
  fun withConnections(connections: List<PickerItem>): Self

  fun withErrors(errors: E): Self

  fun withoutErrors(): Self
}

sealed interface SettingsSaveOutcome<out D : Any, out E : Any> {
  data class Saved<D : Any>(val stored: D) : SettingsSaveOutcome<D, Nothing>

  data class Refused<E : Any>(val errors: E) : SettingsSaveOutcome<Nothing, E>

  data object StorageFull : SettingsSaveOutcome<Nothing, Nothing>

  data object Failed : SettingsSaveOutcome<Nothing, Nothing>
}

interface ConnectionSettingsAdapter<
  Stored : Any,
  Draft : Any,
  State : Any,
  Shown : ConnectionSettingsPageContent<Draft, Errors, Shown>,
  Errors : Any,
  Focus : Any,
  > {
  val loading: State
  val failed: State
  val savedMessage: StringResource

  fun observe(): Flow<Stored>

  fun toDraft(stored: Stored): Draft

  fun sameDraft(first: Draft, second: Draft): Boolean = first == second

  fun page(unsaved: UnsavedCopy<Draft>, connections: List<PickerItem>): Shown

  fun shown(page: Shown): State

  fun refusal(draft: Draft): Errors?

  fun firstFocus(errors: Errors): Focus?

  suspend fun persist(draft: Draft): SettingsSaveOutcome<Draft, Errors>
}

abstract class ConnectionSettingsViewModel<
  Stored : Any,
  Draft : Any,
  State : Any,
  Shown : ConnectionSettingsPageContent<Draft, Errors, Shown>,
  Errors : Any,
  Focus : Any,
  >(
  private val connections: ConnectionRepository,
  private val connectionLookup: ConnectionLookup,
  private val messages: AppMessages,
  private val outlivingPage: ApplicationScope,
  sessions: SettingsPageSessions<Draft, Shown>,
  private val adapter: ConnectionSettingsAdapter<Stored, Draft, State, Shown, Errors, Focus>,
) : ViewModel() {
  private val page = sessions.pageOpened()
  private val session = page.session
  private val reads = StoredReads.values<ConnectionSettingsRead<Stored>>()
  private val focusChannel = Channel<Focus>(Channel.BUFFERED)
  private val saves = settingsPageSaves(session)

  private val following = reads.follow(key = Unit) {
    combine(
      adapter.observe(),
      connectionPickerItems(connections, connectionLookup),
      ::ConnectionSettingsRead,
    )
  }.onEach { read ->
    session.update { current ->
      current.withStored(
        read,
        initial = { (settings, items) ->
          adapter.page(UnsavedCopy.of(adapter.toDraft(settings), adapter::sameDraft), items)
        },
        updated = { shown, (settings, items) ->
          shown.withUnsaved(shown.unsaved.storedNow(adapter.toDraft(settings))).withConnections(items)
        },
      )
    }
  }

  val state: StateFlow<State> = session.values
    .map { it.state(adapter.loading, adapter.failed, adapter::shown) }
    .alongside(following)
    .stateIn(viewModelScope, WhileCollected, adapter.loading)

  val focusRequests: Flow<Focus> = focusChannel.receiveAsFlow()

  override fun onCleared() = page.close()

  fun losesEditsOnLeave(): Boolean = session.value.kept?.unsaved?.losesEditsOnLeave == true

  fun retry() = reads.retry()

  fun discard() = update { it.withUnsaved(it.unsaved.discarded()).withoutErrors().withNote(null) }

  fun save() {
    val start = saves.startSettingsSave(
      refusal = adapter::refusal,
      refused = { shown, errors -> shown.withErrors(errors) },
    )
    when (start) {
      is SaveStart.Started -> outlivingPage.launch { write(start.draft) }
      is SaveStart.Refused -> focusFirst(start.reason)
      null -> Unit
    }
  }

  protected fun update(change: (Shown) -> Shown) = session.update { it.withPage(change) }

  private suspend fun write(draft: Draft) {
    when (val outcome = adapter.persist(draft)) {
      is SettingsSaveOutcome.Saved -> {
        saves.saved(outcome.stored)
        messages.show(AppMessage(getString(adapter.savedMessage)))
      }
      is SettingsSaveOutcome.Refused -> {
        saves.notSaved()
        update { it.withErrors(outcome.errors) }
        focusFirst(outcome.errors)
      }
      SettingsSaveOutcome.StorageFull -> saves.notSaved { it.withNote(SaveFailure.Storage) }
      SettingsSaveOutcome.Failed -> saves.notSaved { it.withNote(SaveFailure.Other) }
    }
  }

  private fun focusFirst(errors: Errors) {
    adapter.firstFocus(errors)?.let { focusChannel.trySend(it) }
  }
}

internal sealed interface SettingsPageSession<D : Any, P : SettingsPageContent<D, P>> :
  OutlivesItsPage<SettingsPageSession<D, P>> {
  val kept: P?

  data class Loading<D : Any, P : SettingsPageContent<D, P>>(
    override val kept: P? = null,
  ) : SettingsPageSession<D, P>

  data class Failed<D : Any, P : SettingsPageContent<D, P>>(
    override val kept: P? = null,
  ) : SettingsPageSession<D, P>

  data class Read<D : Any, P : SettingsPageContent<D, P>>(
    val page: P,
  ) : SettingsPageSession<D, P> {
    override val kept: P get() = page
  }

  fun <R : Any> withStored(
    stored: StoredValue<R>,
    initial: (R) -> P,
    updated: (P, R) -> P,
  ): SettingsPageSession<D, P> = when (stored) {
    StoredValue.Loading -> Loading(kept)
    StoredValue.CouldNotLoad -> Failed(kept)
    is StoredValue.Found -> Read(kept?.let { updated(it, stored.value) } ?: initial(stored.value))
  }

  fun <S> state(loading: S, failed: S, shown: (P) -> S): S = when (this) {
    is Loading -> loading
    is Failed -> failed
    is Read -> shown(page)
  }

  fun withPage(change: (P) -> P): SettingsPageSession<D, P> = when (this) {
    is Loading -> Loading(kept?.let(change))
    is Failed -> Failed(kept?.let(change))
    is Read -> Read(change(page))
  }

  fun withNote(note: SaveFailure?): SettingsPageSession<D, P> = withPage { it.withNote(note) }

  override val isSaving: Boolean get() = kept?.unsaved?.isSaving == true

  override val holdsWhatThePageShouldGetBack: Boolean
    get() = kept?.run { unsaved.isSaving || unsaved.hasChanges || note != null || hasErrors } == true

  override fun withoutWhatOnlyThePageShows(): SettingsPageSession<D, P> = this
}

internal class OpenSettingsPage<D : Any, P : SettingsPageContent<D, P>>(
  val session: StateCell<SettingsPageSession<D, P>>,
  val close: () -> Unit,
)

open class SettingsPageSessions<D : Any, P : SettingsPageContent<D, P>> {
  private val held = MutableStateFlow(PageHold<SettingsPageSession<D, P>>())

  private val session: StateCell<SettingsPageSession<D, P>> = held.asCell().part(
    of = { it.kept ?: SettingsPageSession.Loading() },
    with = PageHold<SettingsPageSession<D, P>>::with,
  )

  internal fun pageOpened(): OpenSettingsPage<D, P> {
    held.update { it.opened() }
    return OpenSettingsPage(session) { held.update { it.closed() } }
  }
}

internal fun <D : Any, P : SettingsPageContent<D, P>> settingsPageSaves(
  cell: StateCell<SettingsPageSession<D, P>>,
): UnsavedSaves<SettingsPageSession<D, P>, D> = UnsavedSaves(
  cell = cell,
  unsavedIn = { it.kept?.unsaved },
  withUnsaved = { current, unsaved -> current.withPage { it.withUnsaved(unsaved) } },
)

internal fun <D : Any, P : SettingsPageContent<D, P>, R : Any>
  UnsavedSaves<SettingsPageSession<D, P>, D>.startSettingsSave(
  refusal: (D) -> R?,
  refused: (P, R) -> P,
): SaveStart<D, R>? = startUnless(
  ready = { current, _ -> current is SettingsPageSession.Read && current.page.canSave },
  refusal = refusal,
  refused = { current, reason -> current.withPage { refused(it, reason) } },
  started = { it.withNote(null) },
)
