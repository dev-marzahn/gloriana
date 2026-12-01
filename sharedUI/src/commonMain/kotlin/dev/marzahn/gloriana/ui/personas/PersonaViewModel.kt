package dev.marzahn.gloriana.ui.personas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.ui.components.PronounEdit
import dev.marzahn.gloriana.ui.itempages.newPageUntilSaved
import dev.marzahn.gloriana.ui.state.DefaultMarked
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import dev.marzahn.gloriana.ui.state.WhileCollected
import dev.marzahn.gloriana.ui.state.markedDefaultWhen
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

sealed interface PersonaIntent {
  sealed interface OnPage : PersonaIntent

  sealed interface OnStored : OnPage

  sealed interface Edit : OnPage, DraftEdit<PersonaFields> {
    override fun replaces(earlier: DraftEdit<PersonaFields>) = earlier::class == this::class
  }

  data class SetName(val text: String) : Edit {
    override fun applied(to: PersonaFields) = to.copy(name = text)
  }

  data class SetDescription(val text: String) : Edit {
    override fun applied(to: PersonaFields) = to.copy(description = text)
  }

  data class SetLabel(val text: String) : Edit {
    override fun applied(to: PersonaFields) = to.copy(personaLabel = text)
  }

  data class SetNote(val text: String) : Edit {
    override fun applied(to: PersonaFields) = to.copy(personaNote = text)
  }

  data class SetPronoun(val form: PronounForm, val text: String) : Edit {
    private val edit = PronounEdit(form, text)

    override fun applied(to: PersonaFields) = to.copy(pronouns = edit.applied(to.pronouns))

    override fun replaces(earlier: DraftEdit<PersonaFields>) = earlier is SetPronoun && edit.replaces(earlier.edit)
  }

  data object Save : OnPage

  data object MakeDefault : OnStored

  data object AskToDelete : OnStored

  data object CancelDelete : OnStored

  data object ConfirmDelete : OnStored

  data object Retry : PersonaIntent
}

sealed interface PersonaPageState {
  data object Loading : PersonaPageState

  data object CouldNotLoad : PersonaPageState

  data object Gone : PersonaPageState

  data class Shown(
    val route: PersonaRoute,
    val stored: Persona?,
    val session: PersonaSession,
    val isDefault: Boolean,
  ) : PersonaPageState {
    val fields: PersonaFields = session.unsaved?.draft ?: stored?.fields ?: PersonaSession.BlankFields

    val savedName: String get() = stored?.fields?.name.orEmpty()

    val losesEditsOnLeave: Boolean get() = session.losesEditsOnLeave

    val canSave: Boolean get() = session.canSave(route)
  }
}

class PersonaViewModel(
  private val repository: PersonaRepository,
  private val lookup: PersonaLookup,
  private val sessions: PersonaSessions,
  private val commands: PersonaCommands,
) : ViewModel() {
  private val route = MutableStateFlow<PersonaRoute?>(null)
  private val reads = StoredReads.rows<DefaultMarked<Persona>>()
  private val nameFocus = Channel<Unit>(Channel.CONFLATED)

  val focusName: Flow<Unit> = nameFocus.receiveAsFlow()

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<PersonaPageState> = route.filterNotNull()
    .flatMapLatest(::pageState)
    .stateIn(viewModelScope, WhileCollected, PersonaPageState.Loading)

  fun show(route: PersonaRoute) {
    this.route.value = route
  }

  fun losesEditsOnLeave(): Boolean = (state.value as? PersonaPageState.Shown)?.losesEditsOnLeave == true

  fun on(intent: PersonaIntent) {
    when (intent) {
      PersonaIntent.Retry -> reads.retry()
      is PersonaIntent.OnPage -> (state.value as? PersonaPageState.Shown)?.let { onPage(it, intent) }
    }
  }

  private fun onPage(page: PersonaPageState.Shown, intent: PersonaIntent.OnPage) {
    val route = page.route
    when (intent) {
      is PersonaIntent.Edit -> sessions.edit(route, page.stored?.fields, intent)
      PersonaIntent.Save -> commands.save(route)?.let { nameFocus.trySend(Unit) }
      is PersonaIntent.OnStored -> page.stored?.let { onStored(page, it, intent) }
    }
  }

  private fun onStored(page: PersonaPageState.Shown, stored: Persona, intent: PersonaIntent.OnStored) {
    when (intent) {
      PersonaIntent.MakeDefault -> if (!page.isDefault) commands.onStored.makeDefault(stored.id, stored.fields.name)
      PersonaIntent.AskToDelete -> if (!page.isDefault) commands.onStored.deletes.askToDelete(stored.id)
      PersonaIntent.CancelDelete -> commands.onStored.deletes.cancelDelete(stored.id)
      PersonaIntent.ConfirmDelete -> commands.onStored.deletes.confirmDelete(stored.id, stored.fields.name)
    }
  }

  private fun pageState(route: PersonaRoute): Flow<PersonaPageState> = when (route) {
    is PersonaRoute.New -> sessions.session(route).newPageUntilSaved(
      savedAs = { session -> PersonaRoute.Saved(route.opening.id).takeIf { session.saved } },
      savedPage = ::pageState,
      newPage = { session -> PersonaPageState.Shown(route, null, session, isDefault = false) },
    )
    is PersonaRoute.Saved -> combine(follow(route), sessions.session(route)) { row, session ->
      when (row) {
        StoredValue.Loading -> PersonaPageState.Loading
        StoredValue.CouldNotLoad -> PersonaPageState.CouldNotLoad
        StoredRow.Gone -> PersonaPageState.Gone
        is StoredValue.Found -> PersonaPageState.Shown(route, row.value.row, session, row.value.isDefault)
      }
    }
  }

  private fun follow(route: PersonaRoute.Saved): Flow<StoredRow<DefaultMarked<Persona>>> =
    reads.follow(route) { repository.persona(route.id).markedDefaultWhen(route.id, lookup.default()) }
      .onEach { row -> if (row is StoredValue.Found) sessions.storedNow(route, row.value.row.fields) }
}
