package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.ui.state.KeyedSessions
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

enum class CharacterSaveFailure { Storage, Gone, Other }

enum class AvatarProblem { CantBeOpened, NotAnImage, Storage }

data class AvatarError(val fileName: String, val problem: AvatarProblem)

data class CharacterSession(
  val unsaved: UnsavedCopy<CharacterCopy>? = null,
  val nameMissing: Boolean = false,
  val depthInvalid: Boolean = false,
  val notSaved: CharacterSaveFailure? = null,
  val avatarError: AvatarError? = null,
  val created: Uuid? = null,
) {
  val isSaving: Boolean get() = unsaved?.isSaving == true

  val losesEditsOnLeave: Boolean get() = unsaved?.losesEditsOnLeave == true

  fun canSave(edited: EditedCharacter, partial: Boolean): Boolean =
    !partial && !isSaving && unsaved != null && (edited is EditedCharacter.New || unsaved.hasChanges)

  val holdsNothing: Boolean
    get() = unsaved?.holdsNothingBeyondTheStoredValue != false && !nameMissing && !depthInvalid &&
      notSaved == null && avatarError == null && created == null

  companion object {
    fun initial(edited: EditedCharacter): CharacterSession = when (edited) {
      is EditedCharacter.Stored -> CharacterSession()
      is EditedCharacter.New -> CharacterSession(unsaved = unsavedCopyOf(CharacterCopy.New))
    }
  }
}

internal fun unsavedCopyOf(copy: CharacterCopy): UnsavedCopy<CharacterCopy> = UnsavedCopy.of(copy, CharacterCopy.Same)

class CharacterSessions {
  private val sessions = KeyedSessions<EditedCharacter, CharacterSession>(CharacterSession::initial) { _, session ->
    session.holdsNothing
  }

  fun session(edited: EditedCharacter): Flow<CharacterSession> = sessions.session(edited)

  fun current(edited: EditedCharacter): CharacterSession = sessions.current(edited)

  fun saves(edited: EditedCharacter): UnsavedSaves<CharacterSession, CharacterCopy> =
    UnsavedSaves(sessions.cell(edited), CharacterSession::unsaved) { session, unsaved ->
      session.copy(unsaved = unsaved)
    }

  fun storedNow(edited: EditedCharacter, stored: CharacterCopy) = sessions.whileHeld(edited) { session ->
    session.copy(unsaved = session.unsaved?.storedNow(stored))
  }

  fun edit(edited: EditedCharacter, latestStored: CharacterCopy?, edit: CharacterEdit) =
    sessions.update(edited) { session ->
      val unsaved = (session.unsaved ?: latestStored?.let(::unsavedCopyOf))
        ?.takeUnless { it.isSaving } ?: return@update session
      edit.answered(session.copy(unsaved = unsaved.edited(edit), notSaved = null))
    }

  fun update(edited: EditedCharacter, change: (CharacterSession) -> CharacterSession) = sessions.update(edited, change)

  fun discard(edited: EditedCharacter) = when (edited) {
    is EditedCharacter.New -> sessions.forget(edited)
    is EditedCharacter.Stored -> sessions.update(edited) { session ->
      if (session.isSaving) session else CharacterSession()
    }
  }

  fun closed(edited: EditedCharacter) = when (edited) {
    is EditedCharacter.New -> sessions.forget(edited)
    is EditedCharacter.Stored -> sessions.update(edited) { session ->
      CharacterSession(unsaved = session.unsaved?.takeIf { it.isSaving })
    }
  }
}
