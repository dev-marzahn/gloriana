package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.ui.components.AvatarError
import dev.marzahn.gloriana.ui.state.HoldsUnsavedCopy
import dev.marzahn.gloriana.ui.state.KeyedSessions
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlin.uuid.Uuid

enum class CharacterSaveFailure { Storage, Gone, Other }

data class CharacterSession(
  override val unsaved: UnsavedCopy<CharacterCopy>? = null,
  val nameMissing: Boolean = false,
  val depthInvalid: Boolean = false,
  val notSaved: CharacterSaveFailure? = null,
  val avatarError: AvatarError? = null,
  val avatarPickToken: Long? = null,
  val created: Uuid? = null,
) : HoldsUnsavedCopy {
  fun canSave(edited: EditedCharacter, partial: Boolean): Boolean =
    !partial && !isSaving && unsaved != null && (edited is EditedCharacter.New || unsaved.hasChanges)

  fun currentCopy(stored: CharacterCopy?): CharacterCopy = unsaved?.draft ?: stored ?: CharacterCopy.New

  val holdsNothing: Boolean
    get() = unsaved?.holdsNothingBeyondTheStoredValue != false && !nameMissing && !depthInvalid &&
      notSaved == null && avatarError == null && avatarPickToken == null && created == null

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
  private val nextPickToken = MutableStateFlow(0L)

  fun beginAvatarPick(edited: EditedCharacter): Long? {
    val token = nextPickToken.updateAndGet { it + 1L }
    return sessions.updateReturning(edited) { session ->
      if (session.isSaving) session to null else session.copy(avatarPickToken = token) to token
    }
  }

  fun finishAvatarPick(
    edited: EditedCharacter,
    token: Long,
    latestStored: CharacterCopy?,
    edit: CharacterEdit.SetAvatar?,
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

  fun discard(edited: EditedCharacter) {
    when (edited) {
      is EditedCharacter.New -> sessions.forget(edited)
      is EditedCharacter.Stored -> sessions.update(edited) { session ->
        if (session.isSaving) session.copy(avatarPickToken = null) else CharacterSession()
      }
    }
  }

  fun closed(edited: EditedCharacter) {
    when (edited) {
      is EditedCharacter.New -> sessions.forget(edited)
      is EditedCharacter.Stored -> sessions.update(edited) { session ->
        CharacterSession(unsaved = session.unsaved?.takeIf { it.isSaving })
      }
    }
  }
}
