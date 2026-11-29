package dev.marzahn.gloriana.ui.connections

import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionDraft
import dev.marzahn.gloriana.logic.connection.ConnectionProblem
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.ConnectionSaveResult
import dev.marzahn.gloriana.logic.connection.KeysUnlock
import dev.marzahn.gloriana.logic.connection.SecretsState
import dev.marzahn.gloriana.logic.connection.api.ConnectionProbe
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.keys.KeysBlocked
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.StateCell
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import dev.marzahn.gloriana.ui.state.part
import dev.marzahn.gloriana.ui.state.update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

typealias FormChange = (ConnectionForm) -> ConnectionForm

internal data class PageSession(
  val stored: StoredRow<ShownConnection> = StoredValue.Loading,
  val unsaved: UnsavedCopy<ConnectionForm>? = null,
  val errors: FormErrors = FormErrors.None,
  val activity: PageActivity = PageActivity.Idle,
  val test: TestOutcome? = null,
  val note: PageNote? = null,
  val modelListNote: ModelListNote? = null,
) {
  private val isSaving: Boolean get() = unsaved?.isSaving == true

  val isIdle: Boolean get() = activity == PageActivity.Idle && !isSaving

  val showsFailedModelList: Boolean
    get() = (activity as? PageActivity.PickingModel)?.list is ModelList.Failed && !isSaving

  fun withUnsaved(change: (UnsavedCopy<ConnectionForm>) -> UnsavedCopy<ConnectionForm>) =
    copy(unsaved = unsaved?.let(change))
}

internal class PageContext(
  val whole: StateCell<ConnectionSession>,
  val scope: CoroutineScope,
  val outlivingPage: CoroutineScope,
  val events: Channel<PageEvent>,
  private val state: StateFlow<ConnectionPageState>,
) {
  val session: StateCell<PageSession> =
    whole.part(ConnectionSession::page) { current, page -> current.copy(page = page) }

  fun page(): ConnectionPageState.Shown? = state.value as? ConnectionPageState.Shown

  fun idlePage(): ConnectionPageState.Shown? = pageWhen { it.isIdle }

  fun pageWhen(startable: (ConnectionSession) -> Boolean): ConnectionPageState.Shown? =
    page()?.takeIf { startable(whole.value) }

  fun launchWhenIdle(start: (PageSession) -> PageSession, work: suspend () -> Unit) =
    launchWhen({ it.isIdle }, start, work)

  fun launchWhen(
    startable: (ConnectionSession) -> Boolean,
    start: (PageSession) -> PageSession,
    work: suspend () -> Unit,
  ) {
    val started = whole.claim { current ->
      current.takeIf(startable)?.let { it.copy(page = start(it.page)) to Unit }
    }
    if (started != null) scope.launch { work() }
  }

  fun changeUnlocked(change: (PageSession) -> PageSession) = whole.update { current ->
    if (current.locksForm) current else current.copy(page = change(current.page))
  }

  fun ready(form: ConnectionForm, waived: Set<ConnectionProblem> = emptySet()): ConnectionDraft? =
    when (val check = form.check(waived)) {
      is FormCheck.Ready -> check.draft
      is FormCheck.Refused -> null.also { showErrors(check.errors, form) }
    }

  fun showErrors(errors: FormErrors, form: ConnectionForm) {
    session.update { it.copy(activity = PageActivity.Idle, errors = errors) }
    errors.firstIn(form.fieldOrder())?.let { events.trySend(PageEvent.Focus(it)) }
  }

  fun activity(activity: PageActivity) = session.update { it.copy(activity = activity) }
}

private class PageUnlockSlot(private val session: StateCell<PageSession>) : UnlockPromptSlot {
  override val prompt: UnlockPrompt? get() = (session.value.activity as? PageActivity.Unlocking)?.prompt

  override fun show(prompt: UnlockPrompt?) = session.update { current ->
    val asking = current.activity as? PageActivity.Unlocking ?: return@update current
    current.copy(activity = prompt?.let { asking.copy(prompt = it) } ?: PageActivity.Idle)
  }
}

private class SaveInFlight(val form: ConnectionForm, val draft: ConnectionDraft)

private suspend fun ChatRepository.afterCreating(
  afterSave: AfterSave,
  created: ConnectionRoute.Saved,
  name: String,
  commands: ConnectionCommands,
): PageEvent = when (afterSave) {
  AfterSave.OpenIt -> PageEvent.Saved(created).also { commands.saved(name) }
  is AfterSave.UseInChat -> when (change(afterSave.chatId, ChatSettingChange.Connection(created.id))) {
    ChatChangeResult.Changed -> PageEvent.UsedInChat.also { commands.saved(name) }
    ChatChangeResult.ChatGone -> PageEvent.Saved(created).also { commands.saved(name) }
    ChatChangeResult.PickedGone, ChatChangeResult.Failed ->
      PageEvent.Saved(created).also { commands.savedButNotSetOnChat(name) }
  }
}

internal class PageWork(
  private val context: PageContext,
  private val repository: ConnectionRepository,
  probe: ConnectionProbe,
  vault: KeyVault,
  keys: KeysUnlock,
  private val commands: ConnectionCommands,
  private val chats: ChatRepository,
) {
  private val session = context.session
  private val passphrase =
    PagePassphrase(context, vault, UnlockFlow(vault, keys::holding, context.scope, PageUnlockSlot(session)))
  private val probing = PageProbing(context, probe, onLocked = passphrase::ask)
  private val subject = PageSubject(context, commands)
  private val saves = UnsavedSaves(context.whole, { it.page.unsaved }) { current, unsaved ->
    current.copy(page = current.page.copy(unsaved = unsaved))
  }

  fun on(intent: PageIntent.PageAction, route: ConnectionRoute) {
    when (intent) {
      is PageIntent.Edit -> edit(intent)
      is PageIntent.Toggle -> changeForm(intent) { it }
      PageIntent.Discard -> context.changeUnlocked { page ->
        page.withUnsaved { it.discarded() }.copy(errors = FormErrors.None, note = null)
      }
      PageIntent.Save -> save(route)
      PageIntent.Test -> probing.test()
      PageIntent.OpenModelList -> probing.openModelList()
      PageIntent.RetryModelList -> probing.retryModelList()
      PageIntent.CloseModelList -> context.activity(PageActivity.Idle)
      is PageIntent.PickModel -> {
        context.activity(PageActivity.Idle)
        edit(PageIntent.Edit(FormField.Model) { it.withPicked(intent.model) })
      }
      is PageIntent.SubjectIntent -> subject.on(intent)
      PageIntent.Unlock -> askToUnlock(AfterUnlock.OnlyUnlock)
      is PageIntent.Passphrase -> passphrase.unlock(intent.intent) { then -> continueWith(then, route) }
      is PageIntent.SetPassphrase -> passphrase.set(intent.intent) { then -> continueWith(then, route) }
    }
  }

  private fun continueWith(then: AfterUnlock, route: ConnectionRoute) {
    when (then) {
      AfterUnlock.Save -> save(route)
      AfterUnlock.Test -> probing.test()
      AfterUnlock.ModelList -> probing.openModelList()
      AfterUnlock.OnlyUnlock -> Unit
      is AfterUnlock.Edit -> applyEdit(then.edit)
    }
  }

  private fun askToUnlock(then: AfterUnlock) {
    context.idlePage() ?: return
    passphrase.ask(then)
  }

  private fun edit(edit: PageIntent.Edit) {
    val page = context.page() ?: return
    if (page.secrets is SecretsState.Locked && page.form.needsKeysToBecome(edit.applied(page.form))) {
      askToUnlock(AfterUnlock.Edit(edit))
    } else {
      applyEdit(edit)
    }
  }

  private fun applyEdit(edit: PageIntent.Edit) = changeForm(edit) { current ->
    current.copy(
      errors = current.errors.without(edit.field),
      modelListNote = current.modelListNote.takeUnless { edit.field == FormField.Model },
    )
  }

  private fun changeForm(edit: PageIntent.FormEdit, adjust: (PageSession) -> PageSession) =
    context.changeUnlocked { page ->
      if (page.unsaved == null) page else adjust(page.withUnsaved { it.edited(edit) }.copy(test = null, note = null))
    }

  private fun save(route: ConnectionRoute) {
    val form = context.whole.value.takeIf { it.isIdle }?.page?.unsaved?.draft ?: return
    val draft = context.ready(form) ?: return
    val started = saves.start(
      ready = { current, unsaved -> current.isIdle && unsaved.draft === form },
      started = { it.copy(page = it.page.copy(note = null, test = null)) },
    )
    if (started != null) context.outlivingPage.launch { finishSave(route, SaveInFlight(form, draft)) }
  }

  private suspend fun finishSave(route: ConnectionRoute, start: SaveInFlight) {
    val result = when (route) {
      is ConnectionRoute.Saved -> repository.update(route.id, start.draft)
      is ConnectionRoute.New -> repository.create(start.draft)
    }
    when (result) {
      is ConnectionSaveResult.Saved -> saved(route, start, result.connection)
      is ConnectionSaveResult.Refused -> notSaved {
        val form = context.page()?.form ?: start.form
        context.showErrors(form.errorsOf(result.problems), form)
      }
      ConnectionSaveResult.NeedsPassphrase ->
        notSaved { context.activity(PageActivity.SettingPassphrase(NewPassphraseEntry())) }
      is ConnectionSaveResult.Blocked -> notSaved {
        when (result.keys) {
          KeysBlocked.Locked -> passphrase.ask(AfterUnlock.Save)
          KeysBlocked.Unavailable -> note(PageNote.KeysBlockedSave(KeysProblem.KeychainUnavailable))
          KeysBlocked.Unreadable -> note(PageNote.KeysBlockedSave(KeysProblem.Unreadable))
        }
      }
      ConnectionSaveResult.StorageFull -> notSaved { note(PageNote.NotSaved(SaveFailure.Storage)) }
      ConnectionSaveResult.Failed, ConnectionSaveResult.Gone, ConnectionSaveResult.Unreadable ->
        notSaved { note(PageNote.NotSaved(SaveFailure.Other)) }
    }
  }

  private suspend fun saved(route: ConnectionRoute, start: SaveInFlight, written: Connection) {
    when (route) {
      is ConnectionRoute.Saved -> {
        saves.saved(ConnectionForm.of(written).withHeaderIdsOf(start.form)) {
          it.copy(page = it.page.copy(errors = FormErrors.None))
        }
        commands.saved(written.fields.name)
      }
      is ConnectionRoute.New -> {
        val edits = session.claim { current ->
          current.copy(activity = PageActivity.OpeningSaved) to current.unsaved?.editsSinceSaveStarted.orEmpty()
        }.orEmpty()
        val created = ConnectionRoute.Saved(written.id, edits)
        context.events.send(chats.afterCreating(route.afterSave, created, written.fields.name, commands))
      }
    }
  }

  private inline fun notSaved(then: () -> Unit) {
    saves.notSaved()
    then()
  }

  private fun note(note: PageNote) = session.update { it.copy(note = note) }
}
