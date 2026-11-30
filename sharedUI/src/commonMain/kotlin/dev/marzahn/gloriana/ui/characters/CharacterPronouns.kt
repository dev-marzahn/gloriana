package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.PronounSaveResult
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.ui.components.PronounEdit
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_pronouns_saved
import dev.marzahn.gloriana.ui.state.KeyedSessions
import dev.marzahn.gloriana.ui.state.SameValue
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedCopy
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private val FollowRetryDelay = 1.seconds

data class PronounSession(val unsaved: UnsavedCopy<Pronouns>? = null, val notSaved: SaveFailure? = null) {
  val isSaving: Boolean get() = unsaved?.isSaving == true

  val canSave: Boolean get() = unsaved?.canSave == true

  val losesEditsOnLeave: Boolean get() = unsaved?.losesEditsOnLeave == true

  fun shown(stored: Pronouns): Pronouns = unsaved?.draft ?: stored

  val holdsNothing: Boolean get() = (unsaved == null || unsaved.holdsNothingBeyondTheStoredValue) && notSaved == null
}

private val SamePronouns = SameValue<Pronouns> { one, other -> one.normalised() == other.normalised() }

class CharacterPronouns(
  private val repository: CharacterRepository,
  private val scope: ApplicationScope,
  private val messages: AppMessages,
) {
  private val sessions = KeyedSessions<Uuid, PronounSession>({ PronounSession() }) { _, session ->
    session.holdsNothing
  }

  init {
    scope.launch { followStoredCharacters() }
  }

  fun session(id: Uuid): Flow<PronounSession> = sessions.session(id)

  fun current(id: Uuid): PronounSession = sessions.current(id)

  fun edit(id: Uuid, stored: Pronouns, edit: PronounEdit) = sessions.update(id) { session ->
    val unsaved = (session.unsaved ?: UnsavedCopy.of(stored, SamePronouns)).takeUnless { it.isSaving }
      ?: return@update session
    session.copy(unsaved = unsaved.edited(edit), notSaved = null)
  }

  fun save(id: Uuid, name: String) {
    val saves = saves(id)
    val pronouns = saves.start(ready = { _, unsaved -> unsaved.canSave }) { it.copy(notSaved = null) } ?: return
    scope.launch {
      when (repository.savePronouns(id, pronouns)) {
        PronounSaveResult.Saved -> {
          saves.saved(pronouns.normalised())
          messages.show(AppMessage(getString(Res.string.snack_pronouns_saved, name)))
        }
        PronounSaveResult.StorageFull -> saves.notSaved { it.copy(notSaved = SaveFailure.Storage) }
        PronounSaveResult.Gone, PronounSaveResult.Failed -> saves.notSaved { it.copy(notSaved = SaveFailure.Other) }
      }
    }
  }

  fun discard(id: Uuid) = sessions.update(id) { session ->
    if (session.isSaving) session else session.copy(unsaved = null, notSaved = null)
  }

  fun closed(id: Uuid) = sessions.update(id) { session ->
    session.copy(unsaved = session.unsaved?.takeIf { it.isSaving }, notSaved = null)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private suspend fun followStoredCharacters() {
    sessions.held.map { it.keys }.distinctUntilChanged()
      .flatMapLatest { ids -> ids.map(::storedCharacter).merge() }
      .collect { (id, stored) -> followStored(id, stored) }
  }

  private fun storedCharacter(id: Uuid): Flow<Pair<Uuid, StoredCharacter?>> =
    repository.storedCharacter(id).map { id to it }.retry {
      delay(FollowRetryDelay)
      true
    }

  private fun followStored(id: Uuid, stored: StoredCharacter?) {
    when (stored) {
      null -> sessions.forget(id)
      is StoredCharacter.Readable -> sessions.whileHeld(id) { session ->
        session.copy(unsaved = session.unsaved?.storedNow(stored.character.pronouns))
      }
      is StoredCharacter.Unreadable -> Unit
    }
  }

  private fun saves(id: Uuid): UnsavedSaves<PronounSession, Pronouns> =
    UnsavedSaves(sessions.cell(id), PronounSession::unsaved) { session, unsaved -> session.copy(unsaved = unsaved) }
}
