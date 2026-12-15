package dev.marzahn.gloriana.ui.presets

import dev.marzahn.gloriana.logic.presets.PresetContent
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
import kotlin.uuid.Uuid

enum class CopyFailure { Storage, ConnectionDeleted, Other }

sealed interface CopyFailed {
  data class OnConnection(val failure: CopyFailure, val connectionName: String) : CopyFailed

  data object ConnectionsUnreadable : CopyFailed
}

data class ImportNotes(
  val fileName: String,
  val credentialsSkipped: Boolean,
  val samplersDroppedNoConnection: Boolean,
  val copyFailed: CopyFailed? = null,
) {
  val hasInfo: Boolean get() = credentialsSkipped || samplersDroppedNoConnection

  val isEmpty: Boolean get() = !hasInfo && copyFailed == null

  fun withoutInfo() = copy(credentialsSkipped = false, samplersDroppedNoConnection = false)
}

data class PresetSession(
  val unsaved: UnsavedCopy<PresetContent>? = null,
  override val work: ItemWork = ItemWork(),
  val notSaved: SaveFailure? = null,
  val importNotes: ImportNotes? = null,
  val saved: Boolean = false,
) : HoldsItemWork<PresetSession> {
  val isSaving: Boolean get() = unsaved?.isSaving == true

  val isIdle: Boolean get() = work.isIdle && !isSaving

  override val canActOnStored: Boolean get() = isIdle

  override fun withWork(work: ItemWork) = copy(work = work)

  fun canSave(edited: EditedPreset): Boolean =
    isIdle && unsaved != null && (edited is EditedPreset.New || unsaved.hasChanges)

  val holdsNothing: Boolean
    get() = unsaved?.holdsNothingBeyondTheStoredValue != false && work.holdsNothing &&
      notSaved == null && importNotes == null && !saved
}

private val StoredPresets = StoredKeys<EditedPreset>(EditedPreset::Stored, EditedPreset::storedId)

class PresetSessions {
  private val sessions = KeyedSessions<EditedPreset, PresetSession>({ PresetSession() }) { edited, session ->
    session.holdsNothing && (edited is EditedPreset.Stored || session.unsaved == null)
  }

  val storedWork: ItemWorkSessions = KeyedItemWork(sessions, StoredPresets)

  fun openNew(edited: EditedPreset.New, defaultContent: () -> PresetContent): Flow<PresetSession> {
    sessions.update(edited) { session ->
      if (session.unsaved != null || session.saved) session
      else session.copy(unsaved = UnsavedCopy.of(defaultContent()))
    }
    return sessions.session(edited)
  }

  fun session(edited: EditedPreset): Flow<PresetSession> = sessions.session(edited)

  fun current(edited: EditedPreset): PresetSession = sessions.current(edited)

  fun saves(edited: EditedPreset): UnsavedSaves<PresetSession, PresetContent> =
    UnsavedSaves(sessions.cell(edited), PresetSession::unsaved) { session, unsaved -> session.copy(unsaved = unsaved) }

  fun storedNow(id: Uuid, stored: PresetContent) = sessions.whileHeld(EditedPreset.Stored(id)) { session ->
    session.copy(unsaved = session.unsaved?.storedNow(stored))
  }

  fun edit(edited: EditedPreset, latestStored: PresetContent, edit: DraftEdit<PresetContent>) = when (edited) {
    is EditedPreset.Stored -> sessions.update(edited) { it.withEdit(latestStored, edit) }
    is EditedPreset.New -> sessions.updateTwo(edited, EditedPreset.Stored(edited.id)) { newSession, storedSession ->
      if (newSession.saved) {
        newSession to storedSession.withEdit(latestStored, edit)
      } else {
        newSession.withEdit(latestStored, edit) to storedSession
      }
    }
  }

  fun finishNewSave(edited: EditedPreset.New, written: PresetContent) =
    sessions.updateTwo(edited, EditedPreset.Stored(edited.id)) { newSession, storedSession ->
      val inFlightSave = newSession.unsaved?.takeIf { it.isSaving }
      if (inFlightSave == null) {
        newSession to storedSession
      } else {
        val postSaveEdits = inFlightSave.editsSinceSaveStarted
        val nextStored = if (postSaveEdits.isEmpty()) {
          storedSession
        } else {
          storedSession.copy(unsaved = (storedSession.unsaved ?: UnsavedCopy.of(written)).withEdits(postSaveEdits))
        }
        newSession.copy(unsaved = null, saved = true) to nextStored
      }
    }

  fun discard(edited: EditedPreset) = when (edited) {
    is EditedPreset.New -> sessions.forget(edited)
    is EditedPreset.Stored -> sessions.update(edited) { it.copy(unsaved = it.unsaved?.discarded(), notSaved = null) }
  }

  fun importNotes(id: Uuid, notes: ImportNotes?) = sessions.update(EditedPreset.Stored(id)) {
    it.copy(importNotes = notes?.takeUnless(ImportNotes::isEmpty))
  }

  fun closed(edited: EditedPreset) = when (edited) {
    is EditedPreset.New -> sessions.forget(edited)
    is EditedPreset.Stored -> {
      sessions.whileHeld(edited) { session ->
        session.copy(unsaved = session.unsaved?.takeIf { it.isSaving }, notSaved = null, importNotes = null)
      }
      storedWork.closed(edited.id)
    }
  }
}

private fun PresetSession.withEdit(latestStored: PresetContent, edit: DraftEdit<PresetContent>) =
  copy(unsaved = (unsaved ?: UnsavedCopy.of(latestStored)).edited(edit), notSaved = null)
