package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.regexscripts.import.SkippedRegexZipEntry
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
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

enum class DepthBound { Min, Max }

data class RegexSetSession(
  override val unsaved: UnsavedCopy<RegexSet>? = null,
  override val work: ItemWork = ItemWork(),
  val nameMissing: Boolean = false,
  val invalidReplacement: Boolean = false,
  val invalidDepthFields: Set<Pair<Uuid, DepthBound>> = emptySet(),
  val notSaved: SaveFailure? = null,
  val saved: Boolean = false,
  val skippedImportFiles: List<SkippedRegexZipEntry> = emptyList(),
  val rejectedJsonFile: String? = null,
) : HoldsItemWork<RegexSetSession>, HoldsUnsavedCopy {
  val invalidDepthScriptIds: Set<Uuid> get() = invalidDepthFields.mapTo(HashSet()) { it.first }

  val isIdle: Boolean get() = work.isIdle && !isSaving

  override val canActOnStored: Boolean get() = isIdle

  override fun withWork(work: ItemWork) = copy(work = work)

  fun canSave(edited: EditedRegexSet): Boolean =
    isIdle && unsaved != null && (edited is EditedRegexSet.New || unsaved.hasChanges)

  val holdsNothing: Boolean
    get() = unsaved?.holdsNothingBeyondTheStoredValue != false && work.holdsNothing && !nameMissing &&
      !invalidReplacement && invalidDepthFields.isEmpty() && notSaved == null && !saved &&
      skippedImportFiles.isEmpty() && rejectedJsonFile == null

  companion object {
    fun initial(edited: EditedRegexSet): RegexSetSession = when (edited) {
      is EditedRegexSet.Stored -> RegexSetSession()
      is EditedRegexSet.New -> RegexSetSession(unsaved = UnsavedCopy.of(blankRegexSet(edited)))
    }
  }
}

fun blankRegexSet(edited: EditedRegexSet) = RegexSet(edited.id, name = "", scripts = emptyList())

private val StoredRegexSets = StoredKeys<EditedRegexSet>(EditedRegexSet::Stored) {
  (it as? EditedRegexSet.Stored)?.id
}

class RegexSetImportNotes internal constructor(
  private val sessions: KeyedSessions<EditedRegexSet, RegexSetSession>,
) {
  fun setSkippedImportFiles(id: Uuid, skippedFiles: List<SkippedRegexZipEntry>) {
    if (skippedFiles.isEmpty()) return
    sessions.update(EditedRegexSet.Stored(id)) { it.copy(skippedImportFiles = skippedFiles) }
  }

  fun dismissSkippedImportFiles(edited: EditedRegexSet) = sessions.update(edited) {
    it.copy(skippedImportFiles = emptyList())
  }

  fun setRejectedJsonFile(edited: EditedRegexSet, fileName: String) = sessions.update(edited) {
    it.copy(rejectedJsonFile = fileName)
  }

  fun dismissRejectedJsonFile(edited: EditedRegexSet) = sessions.update(edited) {
    it.copy(rejectedJsonFile = null)
  }
}

class RegexSetSessions {
  private val sessions = KeyedSessions<EditedRegexSet, RegexSetSession>(RegexSetSession::initial) { _, session ->
    session.holdsNothing
  }

  val storedWork: ItemWorkSessions = KeyedItemWork(sessions, StoredRegexSets)

  val importNotes = RegexSetImportNotes(sessions)

  fun session(edited: EditedRegexSet): Flow<RegexSetSession> = sessions.session(edited)

  fun current(edited: EditedRegexSet): RegexSetSession = sessions.current(edited)

  fun saves(edited: EditedRegexSet): UnsavedSaves<RegexSetSession, RegexSet> =
    UnsavedSaves(sessions.cell(edited), RegexSetSession::unsaved) { session, unsaved ->
      session.copy(unsaved = unsaved)
    }

  fun storedNow(edited: EditedRegexSet, stored: RegexSet) = sessions.whileHeld(edited) { session ->
    session.copy(unsaved = session.unsaved?.storedNow(stored))
  }

  fun edit(edited: EditedRegexSet, latestStored: RegexSet?, edit: DraftEdit<RegexSet>): Boolean {
    var applied = false
    sessions.update(edited) { session ->
      val unsaved = (session.unsaved ?: latestStored?.let { UnsavedCopy.of(it) })
        ?.takeUnless { it.isSaving } ?: return@update session
      applied = true
      session.copy(
        unsaved = unsaved.edited(edit),
        notSaved = null,
        invalidReplacement = false,
        rejectedJsonFile = null,
        nameMissing = session.nameMissing && edit !is RegexSetEdit.SetName,
      )
    }
    return applied
  }

  fun setDepthValidity(edited: EditedRegexSet, scriptId: Uuid, bound: DepthBound, valid: Boolean) {
    val key = scriptId to bound
    sessions.update(edited) { session ->
      val updated = if (valid) session.invalidDepthFields - key else session.invalidDepthFields + key
      if (updated == session.invalidDepthFields) {
        session
      } else {
        session.copy(invalidDepthFields = updated, invalidReplacement = false)
      }
    }
  }

  fun discard(edited: EditedRegexSet) = when (edited) {
    is EditedRegexSet.New -> sessions.forget(edited)
    is EditedRegexSet.Stored -> sessions.update(edited) { session ->
      if (session.isSaving) {
        session
      } else {
        session.copy(
          unsaved = null,
          notSaved = null,
          nameMissing = false,
          invalidReplacement = false,
          invalidDepthFields = emptySet(),
          rejectedJsonFile = null,
        )
      }
    }
  }

  fun closed(edited: EditedRegexSet) = when (edited) {
    is EditedRegexSet.New -> sessions.forget(edited)
    is EditedRegexSet.Stored -> {
      sessions.update(edited) { session ->
        session.copy(
          unsaved = session.unsaved?.takeIf { it.isSaving },
          nameMissing = false,
          invalidReplacement = false,
          invalidDepthFields = emptySet(),
          notSaved = null,
          rejectedJsonFile = null,
          skippedImportFiles = emptyList(),
        )
      }
      storedWork.closed(edited.id)
    }
  }
}
