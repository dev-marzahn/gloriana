package dev.marzahn.gloriana.ui.presets

import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.ui.lists.HoldsItemWork
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.ItemWorkSessions
import dev.marzahn.gloriana.ui.lists.KeyedItemWork
import dev.marzahn.gloriana.ui.lists.StoredKeys
import dev.marzahn.gloriana.ui.state.DraftEdit
import dev.marzahn.gloriana.ui.state.HoldsUnsavedCopy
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

enum class NameFocusRequest { Focus, SelectAll }

data class PresetSession(
  override val unsaved: UnsavedCopy<Preset>? = null,
  override val work: ItemWork = ItemWork(),
  val notSaved: SaveFailure? = null,
  val nameMissing: Boolean = false,
  val nameFocus: NameFocusRequest? = null,
  val importNotes: ImportNotes? = null,
  val savedPreset: Preset? = null,
) : HoldsItemWork<PresetSession>, HoldsUnsavedCopy {
  val saved: Boolean get() = savedPreset != null

  val isIdle: Boolean get() = work.isIdle && !isSaving

  override val canActOnStored: Boolean get() = isIdle

  override fun withWork(work: ItemWork) = copy(work = work)

  fun withNoNameRefused() = copy(nameMissing = true, nameFocus = NameFocusRequest.Focus)

  private fun withoutSaveErrors() = copy(notSaved = null, nameMissing = false, nameFocus = null)

  fun withSaveStarted() = withoutSaveErrors()

  internal fun discarded() = withoutSaveErrors().copy(unsaved = unsaved?.discarded())

  internal fun closed() = withoutSaveErrors().copy(
    unsaved = unsaved?.takeIf { it.isSaving },
    importNotes = null,
  )

  internal fun withEdit(latestStored: Preset, edit: DraftEdit<Preset>): PresetSession {
    val next = (unsaved ?: UnsavedCopy.of(latestStored)).edited(edit)
    return copy(
      unsaved = next,
      notSaved = null,
      nameMissing = nameMissing && next.draft.name.isBlank(),
    )
  }

  fun canSave(edited: EditedPreset): Boolean =
    isIdle && unsaved != null && (edited is EditedPreset.New || unsaved.hasChanges)

  val holdsNothing: Boolean
    get() = unsaved?.holdsNothingBeyondTheStoredValue != false && work.holdsNothing &&
      notSaved == null && !nameMissing && nameFocus != NameFocusRequest.Focus && importNotes == null && !saved
}

private val StoredPresets = StoredKeys<EditedPreset>(EditedPreset::Stored, EditedPreset::storedId)

class PresetSessions {
  private val sessions = KeyedSessions<EditedPreset, PresetSession>({ PresetSession() }) { edited, session ->
    session.holdsNothing && (edited is EditedPreset.Stored || session.unsaved == null)
  }

  val storedWork: ItemWorkSessions = KeyedItemWork(sessions, StoredPresets)

  fun openNew(edited: EditedPreset.New, defaultPreset: () -> Preset): Flow<PresetSession> {
    sessions.update(edited) { session ->
      if (session.unsaved != null || session.saved) session
      else session.copy(unsaved = UnsavedCopy.of(defaultPreset()), nameFocus = NameFocusRequest.SelectAll)
    }
    return sessions.session(edited)
  }

  fun session(edited: EditedPreset): Flow<PresetSession> = sessions.session(edited)

  fun current(edited: EditedPreset): PresetSession = sessions.current(edited)

  fun saves(edited: EditedPreset): UnsavedSaves<PresetSession, Preset> =
    UnsavedSaves(sessions.cell(edited), PresetSession::unsaved) { session, unsaved -> session.copy(unsaved = unsaved) }

  fun storedNow(id: Uuid, stored: Preset) = sessions.whileHeld(EditedPreset.Stored(id)) { session ->
    session.copy(unsaved = session.unsaved?.storedNow(stored))
  }

  fun edit(edited: EditedPreset, latestStored: Preset, edit: DraftEdit<Preset>) = when (edited) {
    is EditedPreset.Stored -> sessions.update(edited) { it.withEdit(latestStored, edit) }
    is EditedPreset.New -> sessions.updateTwo(edited, EditedPreset.Stored(edited.id)) { newSession, storedSession ->
      val savedPreset = newSession.savedPreset
      if (savedPreset != null) {
        newSession to storedSession.withEdit(savedPreset, edit)
      } else {
        newSession.withEdit(latestStored, edit) to storedSession
      }
    }
  }

  fun consumeFocusName(edited: EditedPreset) = sessions.whileHeld(edited) { session ->
    if (session.nameFocus == null) session else session.copy(nameFocus = null)
  }

  fun finishNewSave(edited: EditedPreset.New, written: Preset) =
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
        newSession.copy(unsaved = null, savedPreset = written) to nextStored
      }
    }

  fun discard(edited: EditedPreset) = when (edited) {
    is EditedPreset.New -> sessions.forget(edited)
    is EditedPreset.Stored -> sessions.update(edited) { it.discarded() }
  }

  fun importNotes(id: Uuid, notes: ImportNotes?) = sessions.update(EditedPreset.Stored(id)) {
    it.copy(importNotes = notes?.takeUnless(ImportNotes::isEmpty))
  }

  fun closed(edited: EditedPreset) = when (edited) {
    is EditedPreset.New -> sessions.forget(edited)
    is EditedPreset.Stored -> {
      sessions.whileHeld(edited) { it.closed() }
      storedWork.closed(edited.id)
    }
  }
}
