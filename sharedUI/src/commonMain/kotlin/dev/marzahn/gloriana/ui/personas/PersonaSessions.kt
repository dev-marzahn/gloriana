package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.ui.components.AvatarError
import dev.marzahn.gloriana.ui.lists.HoldsItemWork
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.ItemWorkSessions
import dev.marzahn.gloriana.ui.lists.KeyedItemWork
import dev.marzahn.gloriana.ui.lists.StoredKeys
import dev.marzahn.gloriana.ui.state.KeyedSessions
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet

data class PersonaSession(
  val unsaved: UnsavedCopy<PersonaCopy>? = null,
  override val work: ItemWork = ItemWork(),
  val nameMissing: Boolean = false,
  val notSaved: SaveFailure? = null,
  val avatarError: AvatarError? = null,
  val avatarPickToken: Long? = null,
  val saved: Boolean = false,
) : HoldsItemWork<PersonaSession> {
  val isSaving: Boolean get() = unsaved?.isSaving == true

  val isIdle: Boolean get() = work.isIdle && !isSaving

  override val canActOnStored: Boolean get() = isIdle

  override fun withWork(work: ItemWork) = copy(work = work)

  val losesEditsOnLeave: Boolean get() = unsaved?.losesEditsOnLeave == true

  fun canSave(edited: EditedPersona): Boolean =
    isIdle && unsaved != null && (edited is EditedPersona.New || unsaved.hasChanges)

  fun currentCopy(stored: StoredPersona?): PersonaCopy = unsaved?.draft ?: stored?.copy ?: PersonaCopy.Blank

  val holdsNothing: Boolean
    get() = unsaved?.holdsNothingBeyondTheStoredValue != false && work.holdsNothing && !nameMissing &&
      notSaved == null && avatarError == null && avatarPickToken == null && !saved

  companion object {
    fun initial(edited: EditedPersona): PersonaSession = when (edited) {
      is EditedPersona.Stored -> PersonaSession()
      is EditedPersona.New -> PersonaSession(unsaved = unsavedCopyOf(PersonaCopy.Blank))
    }
  }
}

private fun unsavedCopyOf(copy: PersonaCopy): UnsavedCopy<PersonaCopy> = UnsavedCopy.of(copy, PersonaCopy.Same)

private val StoredPersonas =
  StoredKeys<EditedPersona>(EditedPersona::Stored) { (it as? EditedPersona.Stored)?.id }

class PersonaSessions {
  private val sessions = KeyedSessions<EditedPersona, PersonaSession>(PersonaSession::initial) { _, session ->
    session.holdsNothing
  }
  private val nextPickToken = MutableStateFlow(0L)

  val storedWork: ItemWorkSessions = KeyedItemWork(sessions, StoredPersonas)

  fun beginAvatarPick(edited: EditedPersona): Long? {
    val token = nextPickToken.updateAndGet { it + 1L }
    return sessions.updateReturning(edited) { session ->
      if (session.isSaving) session to null else session.copy(avatarPickToken = token) to token
    }
  }

  fun finishAvatarPick(
    edited: EditedPersona,
    token: Long,
    latestStored: PersonaCopy?,
    edit: PersonaIntent.SetAvatar?,
    error: AvatarError?,
  ) = sessions.whileHeld(edited) { session ->
    if (session.avatarPickToken != token || session.isSaving) {
      session
    } else if (edit != null) {
      val unsaved = session.unsaved ?: latestStored?.let(::unsavedCopyOf)
      if (unsaved == null) {
        session.copy(avatarPickToken = null)
      } else {
        edit.answered(session.copy(unsaved = unsaved.edited(edit), notSaved = null, avatarPickToken = null))
      }
    } else {
      session.copy(avatarError = error, avatarPickToken = null)
    }
  }

  fun session(edited: EditedPersona): Flow<PersonaSession> = sessions.session(edited)

  fun current(edited: EditedPersona): PersonaSession = sessions.current(edited)

  fun saves(edited: EditedPersona): UnsavedSaves<PersonaSession, PersonaCopy> =
    UnsavedSaves(sessions.cell(edited), PersonaSession::unsaved) { session, unsaved ->
      session.copy(unsaved = unsaved)
    }

  fun storedNow(edited: EditedPersona, stored: PersonaCopy) = sessions.whileHeld(edited) { session ->
    session.copy(unsaved = session.unsaved?.storedNow(stored))
  }

  fun edit(edited: EditedPersona, latestStored: PersonaCopy?, edit: PersonaIntent.Edit) =
    sessions.update(edited) { session ->
      val unsaved = (session.unsaved ?: latestStored?.let(::unsavedCopyOf))
        ?.takeUnless { it.isSaving } ?: return@update session
      edit.answered(session.copy(unsaved = unsaved.edited(edit), notSaved = null))
    }

  fun discard(edited: EditedPersona) {
    when (edited) {
      is EditedPersona.New -> sessions.forget(edited)
      is EditedPersona.Stored -> sessions.update(edited) { session ->
        if (session.isSaving) {
          session.copy(avatarPickToken = null)
        } else {
          session.copy(
            unsaved = null,
            notSaved = null,
            nameMissing = false,
            avatarError = null,
            avatarPickToken = null,
          )
        }
      }
    }
  }

  fun closed(edited: EditedPersona) {
    when (edited) {
      is EditedPersona.New -> sessions.forget(edited)
      is EditedPersona.Stored -> {
        sessions.update(edited) { session ->
          session.copy(
            unsaved = session.unsaved?.takeIf { it.isSaving },
            nameMissing = false,
            notSaved = null,
            avatarError = null,
            avatarPickToken = null,
          )
        }
        storedWork.closed(edited.id)
      }
    }
  }
}
