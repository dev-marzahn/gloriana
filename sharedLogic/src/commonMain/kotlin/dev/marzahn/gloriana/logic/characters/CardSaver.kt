package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.app.FallbackLog
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.characters.storage.CharacterContent
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrite
import dev.marzahn.gloriana.logic.characters.storage.CharacterWrites
import dev.marzahn.gloriana.logic.tags.tagKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

internal class CardSaver(
  private val writes: CharacterWrites,
  private val problemLog: ProblemLog,
  private val cardFiles: CoroutineDispatcher = Dispatchers.IO,
) {
  suspend fun save(card: ImportedCard, decision: ImportDecision, folderId: Uuid?): FileImportResult =
    when (decision) {
      ImportDecision.LeaveOut -> FileImportResult.LeftOut
      else -> commitAssets(card)?.let { FileImportResult.Failed(it) }
        ?: saveCommitted(card, decision, folderId = folderId)
    }

  suspend fun commitAssets(card: ImportedCard): ImportFailure? = failingAs({ error ->
    recordedFailure("character import asset commit failed", error)
  }) {
    withContext(cardFiles) { card.commit() }
    null
  }

  suspend fun saveCommitted(
    card: ImportedCard,
    decision: ImportDecision,
    extraTags: List<String> = emptyList(),
    folderId: Uuid? = null,
  ): FileImportResult {
    fun freshContent() = card.newCharacter().withExtraTags(extraTags).copy(folderId = folderId)
    return failingAs({ error ->
      FileImportResult.Failed(recordedFailure("character import save failed", error))
    }) {
      when (decision) {
        ImportDecision.New, ImportDecision.Copy ->
          FileImportResult.Imported(writes.insert(freshContent()), copied = decision == ImportDecision.Copy)
        ImportDecision.UpdateMatch -> when (
          val written = writes.replaceMatchOrInsert(
            card.parsed.fields,
            { previous -> card.replacing(previous).withExtraTags(extraTags) },
            ::freshContent,
          )
        ) {
          is CharacterWrite.Inserted -> FileImportResult.Imported(written.id, copied = false)
          is CharacterWrite.Replaced -> FileImportResult.Updated(written.id)
        }
        ImportDecision.LeaveOut -> FileImportResult.LeftOut
      }
    }
  }

  private fun recordedFailure(problem: String, error: Exception): ImportFailure =
    if (error.isStorageFull()) {
      FallbackLog.record(error)
      ImportFailure.StorageFull
    } else {
      problemLog.record(problem, error)
      ImportFailure.CouldNotSave
    }
}

private fun CharacterContent.withExtraTags(extraTags: List<String>): CharacterContent {
  if (extraTags.isEmpty()) return this
  val merged = (extraTags + tags)
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .distinctBy(::tagKey)
  return copy(tags = merged)
}
