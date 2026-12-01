package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.lorebook.CharacterLorebooks
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.lorebook.LorebookLinks
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.itempages.newPageUntilSaved
import dev.marzahn.gloriana.ui.state.StoredReads
import dev.marzahn.gloriana.ui.state.StoredRow
import dev.marzahn.gloriana.ui.state.StoredValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.scan
import kotlin.uuid.Uuid

private class Read(val row: StoredRow<CharacterRead>, val lastReadable: ReadableCharacter?)

internal class CharacterPageStates(
  private val repository: CharacterRepository,
  private val lorebooks: LorebookRepository,
  private val links: LorebookLinks,
  private val exports: CharacterExports,
  private val assets: AssetFiles,
  private val sessions: CharacterSessions,
  private val deletion: CharacterDeletion,
) {
  private val reads = StoredReads.rows<CharacterRead>()
  private val lorebookLists = StoredReads.values<List<LorebookItem>>()

  fun retry() {
    reads.retry()
    lorebookLists.retry()
  }

  fun of(edited: EditedCharacter): Flow<CharacterPageState> = when (edited) {
    is EditedCharacter.New -> sessions.session(edited)
      .combine(lorebookLists.follow(edited) { lorebooks.lorebooks() }, ::Pair)
      .newPageUntilSaved(
        savedAs = { (session, _) -> session.created?.let(EditedCharacter::Stored) },
        savedPage = ::of,
        newPage = { (session, all) -> newPage(edited, session, all) },
      )
    is EditedCharacter.Stored -> combine(
      follow(edited),
      sessions.session(edited),
      exports.runs.state(edited.id),
      deletion.state,
    ) { read, session, export, delete -> storedPage(edited, read, session, StoredParts(export, delete)) }
  }

  private fun newPage(
    edited: EditedCharacter.New,
    session: CharacterSession,
    all: StoredValue<List<LorebookItem>>,
  ): CharacterPageState = when (all) {
    StoredValue.Loading -> CharacterPageState.Loading
    StoredValue.CouldNotLoad -> CharacterPageState.LorebooksNotLoaded
    is StoredValue.Found ->
      shownPage(edited, stored = null, session, session.unsaved?.draft ?: CharacterCopy.New, all.value)
  }

  private fun shownPage(
    edited: EditedCharacter,
    stored: StoredPage?,
    session: CharacterSession,
    copy: CharacterCopy,
    lorebooks: List<LorebookItem>,
  ) = CharacterPageState.Shown(edited, stored, session, copy, copy.avatar?.let(assets::pathOf), lorebooks)

  private class StoredParts(val export: ExportState?, val delete: DeleteState)

  private fun storedPage(
    edited: EditedCharacter.Stored,
    read: Read,
    session: CharacterSession,
    parts: StoredParts,
  ): CharacterPageState {
    fun shown(readable: ReadableCharacter): CharacterPageState {
      val stored = StoredPage(readable.character, readable.links, parts.export, parts.delete)
      return shownPage(edited, stored, session, session.unsaved?.draft ?: stored.storedCopy, readable.lorebooks)
    }
    return when (read.row) {
      StoredValue.Loading -> CharacterPageState.Loading
      StoredValue.CouldNotLoad -> CharacterPageState.CouldNotLoad(edited.id, parts.delete)
      StoredRow.Gone -> read.lastReadable?.takeIf { session.losesEditsOnLeave }?.let(::shown)
        ?: CharacterPageState.Gone
      is StoredValue.Found -> read.row.readable()?.let(::shown)
        ?: CharacterPageState.CouldNotLoad(edited.id, parts.delete)
    }
  }

  private fun follow(edited: EditedCharacter.Stored): Flow<Read> =
    reads.follow(edited) { characterRead(edited.id) }
      .onEach { row -> row.readable()?.let { sessions.storedNow(edited, copyOf(it.character, it.links)) } }
      .scan(null as Read?) { last, row -> Read(row, row.readable() ?: last?.lastReadable) }
      .filterNotNull()

  private fun characterRead(id: Uuid): Flow<CharacterRead?> = combine(
    repository.storedCharacter(id),
    links.ofCharacter(id),
    lorebooks.lorebooks(),
  ) { stored, links, all -> stored?.let { CharacterRead(it, links, all) } }
}

private class CharacterRead(
  val stored: StoredCharacter,
  val links: CharacterLorebooks,
  val lorebooks: List<LorebookItem>,
)

private class ReadableCharacter(
  val character: Character,
  val links: CharacterLorebooks,
  val lorebooks: List<LorebookItem>,
)

private fun StoredRow<CharacterRead>.readable(): ReadableCharacter? = (this as? StoredValue.Found)?.value?.let { read ->
  (read.stored as? StoredCharacter.Readable)?.let { ReadableCharacter(it.character, read.links, read.lorebooks) }
}
