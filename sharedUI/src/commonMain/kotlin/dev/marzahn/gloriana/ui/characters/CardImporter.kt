package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.ImportStatusListener
import dev.marzahn.gloriana.logic.files.PickedFile
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

interface CardImporter {
  suspend fun import(
    files: List<PickedFile>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    listener: ImportStatusListener,
    folderId: Uuid? = null,
  ): List<FileImportResult>

  suspend fun nameOf(id: Uuid): String?
}

class RepositoryCardImporter(private val repository: CharacterRepository) : CardImporter {
  override suspend fun import(
    files: List<PickedFile>,
    alreadyInLibrary: AlreadyInLibraryQuestion,
    listener: ImportStatusListener,
    folderId: Uuid?,
  ): List<FileImportResult> = repository.import(files, alreadyInLibrary, folderId, listener)

  override suspend fun nameOf(id: Uuid): String? = repository.storedCharacter(id).first()?.name
}
