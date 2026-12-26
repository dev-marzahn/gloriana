package dev.marzahn.gloriana.ui.settings.shortcuts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButtons
import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.logic.shortcuts.ShortcutRefusal
import dev.marzahn.gloriana.ui.itempages.newPageUntilSaved
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn

sealed interface ShortcutIntent {
  sealed interface OnPage : ShortcutIntent

  sealed interface OnStored : OnPage

  data class Edit(val edit: ShortcutEdit) : OnPage

  data class TypeText(val text: String, val caretOffset: Int?) : OnPage

  data object Save : OnPage

  data object AskToDelete : OnStored

  data object CancelDelete : OnStored

  data object ConfirmDelete : OnStored

  data object Retry : ShortcutIntent
}

enum class ShortcutField { Label, Text }

sealed interface ShortcutPageState {
  data object Loading : ShortcutPageState

  data object CouldNotLoad : ShortcutPageState

  data object Gone : ShortcutPageState

  data class Shown(
    val route: ShortcutButtonRoute,
    val stored: ShortcutButton?,
    val session: ShortcutSession,
  ) : ShortcutPageState {
    val fields: ShortcutFields = session.currentFields(stored?.fields)

    val savedLabel: String get() = stored?.fields?.label.orEmpty()

    val canSave: Boolean get() = session.canSave
  }
}

class ShortcutButtonViewModel(
  private val buttons: ShortcutButtons,
  private val sessions: ShortcutSessions,
  private val commands: ShortcutCommands,
) : ViewModel() {
  private val route = MutableStateFlow<ShortcutButtonRoute?>(null)
  private val reads = StoredReads.rows<ShortcutButton>()
  private val refusedField = Channel<ShortcutField>(Channel.CONFLATED)

  val focus: Flow<ShortcutField> = refusedField.receiveAsFlow()

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<ShortcutPageState> = route.filterNotNull()
    .flatMapLatest(::pageState)
    .stateIn(viewModelScope, WhileCollected, ShortcutPageState.Loading)

  fun show(route: ShortcutButtonRoute) {
    this.route.value = route
  }

  fun on(intent: ShortcutIntent) {
    when (intent) {
      ShortcutIntent.Retry -> reads.retry()
      is ShortcutIntent.OnPage -> (state.value as? ShortcutPageState.Shown)?.let { onPage(it, intent) }
    }
  }

  private fun onPage(page: ShortcutPageState.Shown, intent: ShortcutIntent.OnPage) {
    val route = page.route
    when (intent) {
      is ShortcutIntent.Edit -> sessions.edit(route, page.stored?.fields, intent.edit)
      is ShortcutIntent.TypeText -> sessions.current(route).currentFields(page.stored?.fields)
        .editTo(intent.text, intent.caretOffset)
        ?.let { sessions.edit(route, page.stored?.fields, it) }
      ShortcutIntent.Save -> commands.save(route).firstField()?.let(refusedField::trySend)
      is ShortcutIntent.OnStored -> page.stored?.let { onStored(it, intent) }
    }
  }

  private fun onStored(stored: ShortcutButton, intent: ShortcutIntent.OnStored) {
    when (intent) {
      ShortcutIntent.AskToDelete -> commands.deletes.askToDelete(stored.id)
      ShortcutIntent.CancelDelete -> commands.deletes.cancelDelete(stored.id)
      ShortcutIntent.ConfirmDelete -> commands.deletes.confirmDelete(stored.id, stored.fields.label)
    }
  }

  private fun pageState(route: ShortcutButtonRoute): Flow<ShortcutPageState> = when (route) {
    is ShortcutButtonRoute.New -> sessions.session(route).newPageUntilSaved(
      savedAs = { session -> ShortcutButtonRoute.Saved(route.opening.id).takeIf { session.saved } },
      savedPage = ::pageState,
      newPage = { session -> ShortcutPageState.Shown(route, null, session) },
    )
    is ShortcutButtonRoute.Saved -> combine(follow(route), sessions.session(route)) { row, session ->
      when (row) {
        StoredValue.Loading -> ShortcutPageState.Loading
        StoredValue.CouldNotLoad -> ShortcutPageState.CouldNotLoad
        StoredRow.Gone -> ShortcutPageState.Gone
        is StoredValue.Found -> ShortcutPageState.Shown(route, row.value, session)
      }
    }
  }

  private fun follow(route: ShortcutButtonRoute.Saved): Flow<StoredRow<ShortcutButton>> =
    reads.follow(route) { buttons.button(route.id) }
      .onEach { row -> if (row is StoredValue.Found) sessions.storedNow(route, row.value.fields) }
}

private fun Set<ShortcutRefusal>.firstField(): ShortcutField? = when {
  ShortcutRefusal.EmptyLabel in this || ShortcutRefusal.LongLabel in this -> ShortcutField.Label
  ShortcutRefusal.EmptyText in this -> ShortcutField.Text
  else -> null
}
