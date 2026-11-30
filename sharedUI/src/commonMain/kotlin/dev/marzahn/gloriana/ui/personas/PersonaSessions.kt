package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.ui.lists.HoldsItemWork
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.ItemWorkSessions
import dev.marzahn.gloriana.ui.lists.KeyedItemWork
import dev.marzahn.gloriana.ui.lists.StoredKeys
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.KeyedSessions
import dev.marzahn.gloriana.ui.state.SameValue
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import kotlinx.coroutines.flow.Flow

data class PersonaSession(
  val unsaved: UnsavedCopy<PersonaFields>? = null,
  override val work: ItemWork = ItemWork(),
  val nameMissing: Boolean = false,
  val notSaved: SaveFailure? = null,
  val saved: Boolean = false,
) : HoldsItemWork<PersonaSession> {
  val isSaving: Boolean get() = unsaved?.isSaving == true

  val isIdle: Boolean get() = work.isIdle && !isSaving

  override val canActOnStored: Boolean get() = isIdle

  override fun withWork(work: ItemWork) = copy(work = work)

  val losesEditsOnLeave: Boolean get() = unsaved?.losesEditsOnLeave == true

  fun canSave(route: PersonaRoute): Boolean =
    isIdle && unsaved != null && (route is PersonaRoute.New || unsaved.hasChanges)

  val holdsNothing: Boolean
    get() = unsaved?.holdsNothingBeyondTheStoredValue != false && work.holdsNothing && !nameMissing &&
      notSaved == null && !saved

  companion object {
    val BlankFields = PersonaFields(name = "")

    fun initial(route: PersonaRoute): PersonaSession = when (route) {
      is PersonaRoute.Saved -> PersonaSession()
      is PersonaRoute.New -> PersonaSession(unsaved = unsavedCopyOf(BlankFields))
    }
  }
}

private val SamePersonaFields = SameValue<PersonaFields> { one, other -> one.asSaved() == other.asSaved() }

private fun PersonaFields.asSaved(): PersonaFields = copy(pronouns = pronouns.normalised())

private fun unsavedCopyOf(fields: PersonaFields): UnsavedCopy<PersonaFields> = UnsavedCopy.of(fields, SamePersonaFields)

private val StoredPersonas = StoredKeys<PersonaRoute>(PersonaRoute::Saved) { (it as? PersonaRoute.Saved)?.id }

class PersonaSessions {
  private val sessions = KeyedSessions<PersonaRoute, PersonaSession>(PersonaSession::initial) { _, session ->
    session.holdsNothing
  }

  val storedWork: ItemWorkSessions = KeyedItemWork(sessions, StoredPersonas)

  fun session(route: PersonaRoute): Flow<PersonaSession> = sessions.session(route)

  fun current(route: PersonaRoute): PersonaSession = sessions.current(route)

  fun saves(route: PersonaRoute): UnsavedSaves<PersonaSession, PersonaFields> =
    UnsavedSaves(sessions.cell(route), PersonaSession::unsaved) { session, unsaved -> session.copy(unsaved = unsaved) }

  fun storedNow(route: PersonaRoute, stored: PersonaFields) = sessions.whileHeld(route) { session ->
    session.copy(unsaved = session.unsaved?.storedNow(stored))
  }

  fun edit(route: PersonaRoute, latestStored: PersonaFields?, edit: DraftEdit<PersonaFields>) =
    sessions.update(route) { session ->
      val unsaved = (session.unsaved ?: latestStored?.let(::unsavedCopyOf))
        ?.takeUnless { it.isSaving } ?: return@update session
      session.copy(
        unsaved = unsaved.edited(edit),
        notSaved = null,
        nameMissing = session.nameMissing && edit !is PersonaIntent.SetName,
      )
    }

  fun discard(route: PersonaRoute) = when (route) {
    is PersonaRoute.New -> sessions.forget(route)
    is PersonaRoute.Saved -> sessions.update(route) { session ->
      if (session.isSaving) session else session.copy(unsaved = null, notSaved = null, nameMissing = false)
    }
  }

  fun closed(route: PersonaRoute) = when (route) {
    is PersonaRoute.New -> sessions.forget(route)
    is PersonaRoute.Saved -> {
      sessions.update(route) { session ->
        session.copy(unsaved = session.unsaved?.takeIf { it.isSaving }, nameMissing = false, notSaved = null)
      }
      storedWork.closed(route.id)
    }
  }
}
