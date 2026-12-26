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
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.OutlivesItsPage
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

internal class LoadedPage(val saved: Connection?, val form: ConnectionForm)

internal data class PageSession(
  val stored: StoredRow<ShownConnection> = StoredValue.Loading,
  val unsaved: UnsavedCopy<ConnectionForm>? = null,
  val errors: FormErrors = FormErrors.None,
  val activity: PageActivity = PageActivity.Idle,
  val test: TestOutcome? = null,
  val note: PageNote? = null,
  val modelListNote: ModelListNote? = null,
  val refusedEdits: Int = 0,
) : OutlivesItsPage<PageSession> {
  val loaded: LoadedPage?
    get() = (stored as? StoredValue.Found)?.let { found ->
      unsaved?.let { LoadedPage(found.value.connection, it.draft) }
    }

  override val isSaving: Boolean get() = unsaved?.isSaving == true

  val isIdle: Boolean get() = activity == PageActivity.Idle && !isSaving

  val showsFailedModelList: Boolean
    get() = (activity as? PageActivity.PickingModel)?.list is ModelList.Failed && !isSaving

  fun withUnsaved(change: (UnsavedCopy<ConnectionForm>) -> UnsavedCopy<ConnectionForm>) =
    copy(unsaved = unsaved?.let(change))

  override val holdsWhatThePageShouldGetBack: Boolean
    get() = isSaving || unsaved?.hasChanges == true || note != null || errors != FormErrors.None

  override fun withoutWhatOnlyThePageShows() = copy(activity = PageActivity.Idle, test = null, modelListNote = null)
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

  val secrets: SecretsState? get() = (state.value as? ConnectionPageState.Shown)?.secrets

  fun page(): LoadedPage? = session.value.loaded

  fun idlePage(): LoadedPage? = pageWhen { it.isIdle }

  fun pageWhen(startable: (ConnectionSession) -> Boolean): LoadedPage? = page()?.takeIf { startable(whole.value) }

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

private fun ConnectionSession.promptOrNote(prompt: PageActivity.Prompt, ifLeft: PageNote) =
  copy(page = if (isShown) page.copy(activity = prompt) else page.copy(note = ifLeft))

private fun ConnectionSession.noted(note: PageNote) = copy(page = page.copy(note = note))

private class PageUnlockSlot(private val session: StateCell<PageSession>) : UnlockPromptSlot {
  override val prompt: UnlockPrompt? get() = (session.value.activity as? PageActivity.Unlocking)?.prompt

  override fun show(prompt: UnlockPrompt?) = session.update { current ->
    val asking = current.activity as? PageActivity.Unlocking ?: return@update current
    current.copy(activity = prompt?.let { asking.copy(prompt = it) } ?: PageActivity.Idle)
  }
}

private class SaveInFlight(val form: ConnectionForm, val draft: ConnectionDraft)

private sealed interface OpeningCreated {
  class OnThePage(val edits: List<DraftEdit<ConnectionForm>>) : OpeningCreated

  data object NoPageLeft : OpeningCreated
}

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

private class PageSubject(private val context: PageContext, private val commands: ConnectionCommands) {
  fun on(intent: PageIntent.SubjectIntent) {
    val saved = context.page()?.saved ?: return
    val onStored = commands.onStored
    when (intent) {
      PageIntent.MakeDefault -> onStored.makeDefault(saved.id, saved.fields.name)
      PageIntent.AskToDelete -> onStored.deletes.askToDelete(saved.id)
      PageIntent.CancelDelete -> onStored.deletes.cancelDelete(saved.id)
      PageIntent.ConfirmDelete -> onStored.deletes.confirmDelete(saved.id, saved.fields.name)
    }
  }
}

private class PageFormEdits(private val context: PageContext, private val askToUnlock: (AfterUnlock) -> Unit) {
  fun on(intent: PageIntent.FormIntent) {
    when (intent) {
      is PageIntent.Edit -> edit(intent)
      is PageIntent.TypeSampler -> context.page()?.let { edit(intent.editOn(it.form)) }
      is PageIntent.Toggle -> change(intent) { it }
      PageIntent.Discard -> context.changeUnlocked { page ->
        page.withUnsaved { it.discarded() }.copy(errors = FormErrors.None, note = null)
      }
    }
  }

  private fun edit(edit: PageIntent.Edit) {
    val page = context.page() ?: return
    if (context.secrets is SecretsState.Locked && page.form.needsKeysToBecome(edit.applied(page.form))) {
      context.session.update { it.copy(refusedEdits = it.refusedEdits + 1) }
      askToUnlock(AfterUnlock.Edit(edit))
    } else {
      apply(edit)
    }
  }

  fun apply(edit: PageIntent.Edit) = change(edit) { current ->
    current.copy(
      errors = current.errors.without(edit.field),
      modelListNote = current.modelListNote.takeUnless { edit.field == FormField.Model },
    )
  }

  private fun change(edit: PageIntent.FormEdit, adjust: (PageSession) -> PageSession) =
    context.changeUnlocked { page ->
      if (page.unsaved == null) page else adjust(page.withUnsaved { it.edited(edit) }.copy(test = null, note = null))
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
  private val formEdits = PageFormEdits(context, ::askToUnlock)
  private val saves = UnsavedSaves(context.whole, { it.page.unsaved }) { current, unsaved ->
    current.copy(page = current.page.copy(unsaved = unsaved))
  }

  fun on(intent: PageIntent.PageAction, route: ConnectionRoute) {
    when (intent) {
      is PageIntent.FormIntent -> formEdits.on(intent)
      PageIntent.Save -> save(route)
      PageIntent.Test -> probing.test()
      PageIntent.OpenModelList -> probing.openModelList()
      PageIntent.RetryModelList -> probing.retryModelList()
      PageIntent.CloseModelList -> context.activity(PageActivity.Idle)
      is PageIntent.PickModel -> {
        context.activity(PageActivity.Idle)
        formEdits.on(PageIntent.Edit(FormField.Model) { it.withPicked(intent.model) })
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
      is AfterUnlock.Edit -> formEdits.apply(then.edit)
    }
  }

  private fun askToUnlock(then: AfterUnlock) {
    context.idlePage() ?: return
    passphrase.ask(then)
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
      is ConnectionSaveResult.Refused ->
        saves.refused(start, result.problems)?.let { context.events.trySend(PageEvent.Focus(it)) }
      ConnectionSaveResult.NeedsPassphrase -> saves.notSaved {
        it.promptOrNote(
          PageActivity.SettingPassphrase(NewPassphraseEntry()),
          ifLeft = PageNote.KeysNeededSave(KeysNeed.Passphrase),
        )
      }
      is ConnectionSaveResult.Blocked -> blocked(result.keys)
      ConnectionSaveResult.StorageFull -> saves.notSaved { it.noted(PageNote.NotSaved(SaveFailure.Storage)) }
      ConnectionSaveResult.Failed, ConnectionSaveResult.Gone, ConnectionSaveResult.Unreadable ->
        saves.notSaved { it.noted(PageNote.NotSaved(SaveFailure.Other)) }
    }
  }

  fun countIfDamaged() = passphrase.countIfDamaged()

  private fun blocked(keys: KeysBlocked) = when (keys) {
    KeysBlocked.Locked ->
      saves.notSaved { it.promptOrNote(passphrase.prompt(AfterUnlock.Save), PageNote.KeysNeededSave(KeysNeed.Unlock)) }
    KeysBlocked.Unavailable -> saves.notSaved { it.noted(PageNote.KeysBlockedSave(KeysProblem.KeychainUnavailable)) }
    KeysBlocked.Unreadable -> saves.notSaved { it.noted(PageNote.KeysBlockedSave(KeysProblem.Unreadable)) }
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
        val opening = context.whole.claim { current ->
          when {
            current.isShown -> current.copy(page = current.page.copy(activity = PageActivity.OpeningSaved)) to
              OpeningCreated.OnThePage(current.page.unsaved?.editsSinceSaveStarted.orEmpty())
            else -> current.copy(page = PageSession()) to OpeningCreated.NoPageLeft
          }
        } ?: return
        val name = written.fields.name
        when (opening) {
          is OpeningCreated.OnThePage -> context.events.send(
            chats.afterCreating(route.afterSave, ConnectionRoute.Saved(written.id, opening.edits), name, commands),
          )
          OpeningCreated.NoPageLeft ->
            chats.afterCreating(route.afterSave, ConnectionRoute.Saved(written.id), name, commands)
        }
      }
    }
  }

}

private class RefusedFocus(val field: FormField?)

private fun UnsavedSaves<ConnectionSession, ConnectionForm>.refused(
  start: SaveInFlight,
  problems: Set<ConnectionProblem>,
): FormField? = notSavedReturning { current ->
  val form = current.page.unsaved?.draft ?: start.form
  val errors = form.errorsOf(problems)
  val shown = current.copy(page = current.page.copy(activity = PageActivity.Idle, errors = errors))
  shown to RefusedFocus(errors.firstIn(form.fieldOrder())?.takeIf { current.isShown })
}?.field
