package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.ui.lists.HoldsItemWork
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.ItemWorkSessions
import dev.marzahn.gloriana.ui.lists.KeyedItemWork
import dev.marzahn.gloriana.ui.lists.StoredKeys
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.KeyedSessions
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import kotlinx.coroutines.flow.Flow

data class LorebookSession(
  val unsaved: UnsavedCopy<LorebookCopy>? = null,
  override val work: ItemWork = ItemWork(),
  val nameMissing: Boolean = false,
  val notSaved: SaveFailure? = null,
  val saved: Boolean = false,
) : HoldsItemWork<LorebookSession> {
  val isSaving: Boolean get() = unsaved?.isSaving == true

  val isIdle: Boolean get() = work.isIdle && !isSaving

  override val canActOnStored: Boolean get() = isIdle

  override fun withWork(work: ItemWork) = copy(work = work)

  val losesEditsOnLeave: Boolean get() = unsaved?.losesEditsOnLeave == true

  fun canSave(edited: EditedLorebook): Boolean =
    isIdle && unsaved != null && (edited is EditedLorebook.New || unsaved.hasChanges)

  val holdsNothing: Boolean
    get() = unsaved?.holdsNothingBeyondTheStoredValue != false && work.holdsNothing && !nameMissing &&
      notSaved == null && !saved

  companion object {
    fun initial(edited: EditedLorebook): LorebookSession = when (edited) {
      is EditedLorebook.Stored -> LorebookSession()
      is EditedLorebook.New -> LorebookSession(
        unsaved = UnsavedCopy.of(LorebookCopy(blankLorebook(edited)), LorebookCopy.Same),
      )
    }
  }
}

fun blankLorebook(edited: EditedLorebook) = Lorebook(edited.id, name = "", global = false, entries = emptyList())

private val StoredLorebooks = StoredKeys<EditedLorebook>(EditedLorebook::Stored) { (it as? EditedLorebook.Stored)?.id }

class LorebookSessions {
  private val sessions = KeyedSessions<EditedLorebook, LorebookSession>(LorebookSession::initial) { _, session ->
    session.holdsNothing
  }

  val storedWork: ItemWorkSessions = KeyedItemWork(sessions, StoredLorebooks)

  fun session(edited: EditedLorebook): Flow<LorebookSession> = sessions.session(edited)

  fun current(edited: EditedLorebook): LorebookSession = sessions.current(edited)

  fun saves(edited: EditedLorebook): UnsavedSaves<LorebookSession, LorebookCopy> =
    UnsavedSaves(sessions.cell(edited), LorebookSession::unsaved) { session, unsaved ->
      session.copy(unsaved = unsaved)
    }

  fun storedNow(edited: EditedLorebook, stored: LorebookCopy) = sessions.whileHeld(edited) { session ->
    session.copy(unsaved = session.unsaved?.storedNow(stored))
  }

  fun edit(edited: EditedLorebook, latestStored: LorebookCopy?, edit: DraftEdit<LorebookCopy>) =
    sessions.update(edited) { session ->
      val unsaved = (session.unsaved ?: latestStored?.let { UnsavedCopy.of(it, LorebookCopy.Same) })
        ?.takeUnless { it.isSaving } ?: return@update session
      session.copy(
        unsaved = unsaved.edited(edit),
        notSaved = null,
        nameMissing = session.nameMissing && edit !is LorebookEdit.SetName,
      )
    }

  fun discard(edited: EditedLorebook) = when (edited) {
    is EditedLorebook.New -> sessions.forget(edited)
    is EditedLorebook.Stored -> sessions.update(edited) { session ->
      if (session.isSaving) session else session.copy(unsaved = null, notSaved = null, nameMissing = false)
    }
  }

  fun closed(edited: EditedLorebook) = when (edited) {
    is EditedLorebook.New -> sessions.forget(edited)
    is EditedLorebook.Stored -> {
      sessions.update(edited) { session ->
        session.copy(unsaved = session.unsaved?.takeIf { it.isSaving }, nameMissing = false, notSaved = null)
      }
      storedWork.closed(edited.id)
    }
  }
}
