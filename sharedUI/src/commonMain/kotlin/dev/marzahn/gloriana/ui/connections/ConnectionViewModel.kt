package dev.marzahn.gloriana.ui.connections

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.KeysUnlock
import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.logic.connection.SamplerRange
import dev.marzahn.gloriana.logic.connection.SecretsState
import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.logic.connection.api.ConnectionProbe
import dev.marzahn.gloriana.logic.connection.api.HostModel
import dev.marzahn.gloriana.logic.connection.secretChecks
import dev.marzahn.gloriana.logic.connection.secretsState
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.StateCell
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.WhileCollected
import dev.marzahn.gloriana.ui.state.alongside
import dev.marzahn.gloriana.ui.state.asCell
import dev.marzahn.gloriana.ui.state.defaultIdsOf
import dev.marzahn.gloriana.ui.state.markedDefaultWhen
import dev.marzahn.gloriana.ui.state.switchingCell
import dev.marzahn.gloriana.ui.state.update
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn

sealed interface PageIntent {
  sealed interface PageAction : PageIntent

  sealed interface FormIntent : PageAction

  sealed interface FormEdit : FormIntent, DraftEdit<ConnectionForm>

  class Edit(val field: FormField, val change: FormChange) : FormEdit {
    override fun applied(to: ConnectionForm) = change(to)

    override fun replaces(earlier: DraftEdit<ConnectionForm>) = earlier is Edit && earlier.field == field
  }

  class Toggle(val change: FormChange) : FormEdit {
    override fun applied(to: ConnectionForm) = change(to)
  }

  data class TypeSampler(val sampler: Sampler, val text: String, val range: SamplerRange) : FormIntent {
    fun editOn(form: ConnectionForm): Edit {
      val amount = form.samplers.typed(sampler, text, range)
      return Edit(FormField.SamplerField(sampler)) { it.copy(samplers = it.samplers.with(sampler, amount)) }
    }
  }

  data object Discard : FormIntent

  data object Save : PageAction

  sealed interface ProbeIntent : PageAction

  data object Test : ProbeIntent

  data object OpenModelList : ProbeIntent

  data object RetryModelList : ProbeIntent

  data object CloseModelList : ProbeIntent

  data class PickModel(val model: HostModel) : ProbeIntent

  sealed interface SubjectIntent : PageAction

  data object MakeDefault : SubjectIntent

  data object AskToDelete : SubjectIntent

  data object CancelDelete : SubjectIntent

  data object ConfirmDelete : SubjectIntent

  data object Unlock : PageAction

  data class Passphrase(val intent: PassphraseIntent) : PageAction

  data class SetPassphrase(val intent: NewPassphraseIntent) : PageAction

  data object Retry : PageIntent
}

sealed interface PageEvent {
  data class Focus(val field: FormField) : PageEvent

  data class Saved(val route: ConnectionRoute.Saved) : PageEvent

  data object UsedInChat : PageEvent
}

internal class ShownConnection(
  val connection: Connection?,
  val isDefault: Boolean,
  val showDefaultMark: Boolean,
  val summaries: SummariesOnDelete,
)

class ConnectionViewModel(
  private val repository: ConnectionRepository,
  private val lookup: ConnectionLookup,
  probe: ConnectionProbe,
  vault: KeyVault,
  keys: KeysUnlock,
  commands: ConnectionCommands,
  private val sessions: ConnectionSessions,
  chats: ChatRepository,
  outlivingPage: ApplicationScope,
) : ViewModel() {
  private val opened = MutableStateFlow<OpenPage?>(null)
  private val noPage = MutableStateFlow(ConnectionSession(isShown = false)).asCell()
  private val reads = StoredReads.rows<ShownConnection>()
  private val eventChannel = Channel<PageEvent>(Channel.BUFFERED)
  val events: Flow<PageEvent> = eventChannel.receiveAsFlow()

  @OptIn(ExperimentalCoroutinesApi::class)
  private val following: Flow<Unit> = opened.filterNotNull().flatMapLatest { page ->
    when (val route = page.route) {
      is ConnectionRoute.Saved ->
        vault.secretChecks(followed(route, page).map { listOfNotNull(it.connectionOrNull()) })
      is ConnectionRoute.New -> emptyFlow()
    }
  }

  private val routedCell = opened.switchingCell(::cellOf)

  private val countingDamagedKeys: Flow<Unit> = routedCell.values
    .map { (it.page.activity as? PageActivity.Unlocking)?.prompt == UnlockPrompt.CountingDamaged }
    .distinctUntilChanged()
    .filter { it }
    .map { work.countIfDamaged() }

  val state: StateFlow<ConnectionPageState> =
    combine(
      routedCell.values,
      vault.state,
      vault.findings,
    ) { whole, vaultState, findings ->
      val current = whole.page
      val found = when (val stored = current.stored) {
        StoredValue.Loading -> return@combine ConnectionPageState.Loading
        StoredValue.CouldNotLoad -> return@combine ConnectionPageState.CouldNotLoad
        StoredRow.Gone -> return@combine ConnectionPageState.Gone
        is StoredValue.Found -> stored.value
      }
      ConnectionPageState.Shown(
        saved = found.connection,
        isDefault = found.isDefault,
        showDefaultMark = found.showDefaultMark,
        summaries = found.summaries,
        unsaved = current.unsaved ?: return@combine ConnectionPageState.Loading,
        errors = current.errors,
        secrets = found.connection?.secretsState(vaultState, findings) ?: SecretsState.Usable,
        activity = current.activity,
        work = whole.work,
        test = current.test,
        note = current.note,
        modelListNote = current.modelListNote,
        isIdle = whole.isIdle,
        canEdit = !whole.locksForm,
        refusedEdits = current.refusedEdits,
      )
    }.alongside(merge(following, countingDamagedKeys))
      .stateIn(viewModelScope, WhileCollected, ConnectionPageState.Loading)

  private val work = PageWork(
    PageContext(routedCell, viewModelScope, outlivingPage, eventChannel, state),
    repository,
    probe,
    vault,
    keys,
    commands,
    chats,
  )

  fun show(route: ConnectionRoute) {
    val shown = opened.value
    if (shown?.route == route) return
    closePage()
    val page = OpenPage(route, sessions.pageOpened(route))
    if (route is ConnectionRoute.New) sessions.page(route, page.key).update { it.startedFrom(route) }
    opened.value = page
  }

  fun losesEditsOnLeave(): Boolean = routedCell.value.page.unsaved?.losesEditsOnLeave == true

  override fun onCleared() = closePage()

  private fun closePage() {
    opened.value?.let { sessions.pageClosed(it.route, it.key) }
  }

  private fun cellOf(page: OpenPage?): StateCell<ConnectionSession> =
    page?.let { sessions.page(it.route, it.key) } ?: noPage

  fun on(intent: PageIntent) {
    val current = opened.value?.route ?: return
    when (intent) {
      PageIntent.Retry -> reads.retry()
      is PageIntent.PageAction -> work.on(intent, current)
    }
  }

  private fun followed(route: ConnectionRoute.Saved, page: OpenPage): Flow<StoredRow<ShownConnection>> =
    reads.follow(route.id) {
      val summaries = repository.summaryConnectionUse()
      val defaults = defaultIdsOf(repository.connections(), lookup.default(), Connection::id) { it.fields.name }
      val marked = repository.connection(route.id).markedDefaultWhen(route.id, defaults)
      combine(marked, summaries) { saved, use ->
        saved?.let { ShownConnection(it.row, it.isDefault, it.showDefaultMark, use.onDelete(it.row.id)) }
      }
    }.onEach { side ->
      if (opened.value == page) {
        sessions.page(route, page.key).update {
          it.copy(page = it.page.withStored(side, route.editsDuringItsFirstSave))
        }
      }
    }
}

private data class OpenPage(val route: ConnectionRoute, val key: PageKey)

private fun ConnectionSession.startedFrom(route: ConnectionRoute.New): ConnectionSession =
  if (page.unsaved != null) {
    this
  } else {
    copy(
      page = PageSession(
        stored = StoredValue.Found(
          ShownConnection(null, isDefault = false, showDefaultMark = false, SummariesOnDelete.Unaffected),
        ),
        unsaved = unsavedForm(route.start.form()),
      ),
    )
  }

private fun StoredRow<ShownConnection>.connectionOrNull(): Connection? = (this as? StoredValue.Found)?.value?.connection

internal fun unsavedForm(stored: ConnectionForm): UnsavedCopy<ConnectionForm> =
  UnsavedCopy.of(stored, ConnectionForm::sameAs)

private fun PageSession.withStored(
  side: StoredRow<ShownConnection>,
  firstEdits: List<DraftEdit<ConnectionForm>>,
): PageSession {
  val connection = side.connectionOrNull() ?: return copy(stored = side)
  val form = ConnectionForm.of(connection).withHeaderIdsOf(unsaved?.beingSaved, unsaved?.draft, unsaved?.baseline)
  val following = unsaved ?: unsavedForm(form).withEdits(firstEdits)
  return copy(stored = side, unsaved = following.storedNow(form))
}

private fun NewConnectionStart.form(): ConnectionForm = when (this) {
  is NewConnectionStart.FromTemplate -> ConnectionForm.of(template)
  NewConnectionStart.FromNothing -> ConnectionForm.fromNothing
}
