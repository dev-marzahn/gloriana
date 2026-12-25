package dev.marzahn.gloriana.logic.tavo

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CardJsonWithAvatar
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.FileImportStatus
import dev.marzahn.gloriana.logic.characters.ImportFailure

internal class TavoCharacters(
  private val characters: CharacterRepository,
  private val characterLookup: CharacterLookup,
) {
  suspend fun importAll(
    rows: List<TavoCharacterRow>,
    avatars: TavoAvatars,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    state: TavoRunState,
  ) {
    if (rows.isEmpty()) return
    state.startKind(TavoItemKind.Character)
    val cards = rows.map { row ->
      val label = row.label()
      CardJsonWithAvatar(label, cardJson = row.toCardJsonBytes(), avatarFile = avatars.file(row.avatar, label))
    }
    characters.importCards(cards, alreadyInLibrary) { index, status ->
      if (status is FileImportStatus.Done) {
        recordResult(rows[index], cards[index].name, status.result, state)
        state.advance()
      }
    }
    for (row in rows) {
      if (row.id !in state.characterIds && row.id in state.leftOutCharacterIds) {
        characterLookup.findMatchId(row.name, row.creator)?.let { state.characterIds[row.id] = it }
      }
    }
  }
}

private fun recordResult(
  row: TavoCharacterRow,
  displayName: String,
  result: FileImportResult,
  state: TavoRunState,
) {
  when (result) {
    is FileImportResult.Imported -> {
      state.characterIds[row.id] = result.id
      state.importedOrUpdatedCharacterIds += row.id
      val detail = if (result.copied) TavoImportedDetail.Copied else TavoImportedDetail.New
      state.imported += TavoImportedItem(displayName, TavoItemKind.Character, result.id, detail)
    }
    is FileImportResult.Updated -> {
      state.characterIds[row.id] = result.id
      state.importedOrUpdatedCharacterIds += row.id
      state.imported += TavoImportedItem(displayName, TavoItemKind.Character, result.id, TavoImportedDetail.Updated)
    }
    FileImportResult.LeftOut -> {
      state.leftOutCharacterIds += row.id
      state.skipped += TavoSkippedItem(displayName, TavoItemKind.Character, TavoSkipReason.DuplicateLeftOut)
    }
    is FileImportResult.Failed -> {
      if (result.reason == ImportFailure.StorageFull) state.storageFull = true
      state.failed += TavoFailedItem(displayName, TavoItemKind.Character, TavoItemFailure.Card(result.reason))
    }
  }
}
