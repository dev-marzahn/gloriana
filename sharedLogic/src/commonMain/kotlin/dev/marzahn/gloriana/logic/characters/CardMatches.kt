package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.characters.storage.CharacterDao
import dev.marzahn.gloriana.logic.characters.storage.isReadable
import dev.marzahn.gloriana.logic.characters.storage.keptLorebook
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.characters.storage.toSummary

internal class CardMatches(
  private val dao: CharacterDao,
  private val cardLorebooks: CardLorebookStore,
) {
  suspend fun matchFor(card: ImportedCard, fileName: String, filesLeft: Int): AlreadyInLibrary? {
    val match = readableMatch(card.parsed.fields) ?: return null
    return AlreadyInLibrary(
      fileName,
      match.summary,
      filesLeft,
      lorebooks = cardLorebooks.onUpdate(match.summary.id, kept = match.keptLorebook, fromFile = card.lorebook),
      fileHoldsNoFiles = card is ImportedCard.JsonOnly,
    )
  }

  private suspend fun readableMatch(fields: CharacterFields): ReadableMatch? {
    val summary = dao.lastImportedMatch(matchKey(fields.name), matchKey(fields.creator))?.toSummary()
    val rows = summary?.let { dao.rows(it.id) }
    return if (summary != null && rows != null && rows.isReadable()) {
      ReadableMatch(summary, rows.keptLorebook()?.lorebook)
    } else {
      null
    }
  }
}

private class ReadableMatch(val summary: CharacterSummary, val keptLorebook: FileLorebook?)
