package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.scan

private class Read(val row: StoredRow<StoredCharacter>, val lastReadable: Character?)

internal class CharacterPageStates(
  private val repository: CharacterRepository,
  private val exports: CharacterExports,
  private val assets: AssetFiles,
  private val sessions: CharacterSessions,
  private val deletion: CharacterDeletion,
) {
  private val reads = StoredReads.rows<StoredCharacter>()

  fun retry() = reads.retry()

  @OptIn(ExperimentalCoroutinesApi::class)
  fun of(edited: EditedCharacter): Flow<CharacterPageState> = when (edited) {
    is EditedCharacter.New -> sessions.session(edited).flatMapLatest { session ->
      session.created?.let { of(EditedCharacter.Stored(it)) } ?: flowOf(newPage(edited, session))
    }
    is EditedCharacter.Stored -> combine(
      follow(edited),
      sessions.session(edited),
      exports.runs.state(edited.id),
      deletion.state,
    ) { read, session, export, delete -> storedPage(edited, read, session, export, delete) }
  }

  private fun newPage(edited: EditedCharacter.New, session: CharacterSession) =
    shownPage(edited, stored = null, session, session.unsaved?.draft ?: CharacterCopy.New)

  private fun shownPage(edited: EditedCharacter, stored: StoredPage?, session: CharacterSession, copy: CharacterCopy) =
    CharacterPageState.Shown(edited, stored, session, copy, copy.avatar?.let(assets::pathOf))

  private fun storedPage(
    edited: EditedCharacter.Stored,
    read: Read,
    session: CharacterSession,
    export: ExportState?,
    delete: DeleteState,
  ): CharacterPageState {
    fun shown(character: Character): CharacterPageState {
      val copy = session.unsaved?.draft ?: copyOf(character)
      return shownPage(edited, StoredPage(character, export, delete), session, copy)
    }
    return when (val row = read.row) {
      StoredValue.Loading -> CharacterPageState.Loading
      StoredValue.CouldNotLoad -> CharacterPageState.CouldNotLoad(edited.id, delete)
      StoredRow.Gone -> read.lastReadable?.takeIf { session.losesEditsOnLeave }?.let(::shown)
        ?: CharacterPageState.Gone
      is StoredValue.Found -> when (val stored = row.value) {
        is StoredCharacter.Readable -> shown(stored.character)
        is StoredCharacter.Unreadable -> CharacterPageState.CouldNotLoad(edited.id, delete)
      }
    }
  }

  private fun follow(edited: EditedCharacter.Stored): Flow<Read> =
    reads.follow(edited) { repository.storedCharacter(edited.id) }
      .onEach { row -> row.readable()?.let { sessions.storedNow(edited, copyOf(it)) } }
      .scan(null as Read?) { last, row -> Read(row, row.readable() ?: last?.lastReadable) }
      .filterNotNull()
}

private fun StoredRow<StoredCharacter>.readable(): Character? =
  ((this as? StoredValue.Found)?.value as? StoredCharacter.Readable)?.character
