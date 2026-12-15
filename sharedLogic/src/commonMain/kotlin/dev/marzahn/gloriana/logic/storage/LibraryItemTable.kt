package dev.marzahn.gloriana.logic.storage

import dev.marzahn.gloriana.logic.library.LibraryItemKind
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

internal data class FolderItemCountRow(
  val folderId: Uuid,
  val itemCount: Int,
)

internal interface LibraryItemTable {
  suspend fun exists(id: Uuid): Boolean

  suspend fun setFolder(id: Uuid, folderId: Uuid?, now: Long): Int

  suspend fun moveFolderContents(fromFolderId: Uuid, toFolderId: Uuid?, now: Long)

  fun observeFolder(id: Uuid): Flow<Uuid?>
}

internal fun LibraryItemKind.tableName(): String = when (this) {
  LibraryItemKind.Character -> "characters"
  LibraryItemKind.Persona -> "personas"
  LibraryItemKind.Lorebook -> "lorebooks"
  LibraryItemKind.Preset -> "presets"
}

internal interface SearchableItemTable : LibraryItemTable {
  suspend fun setTagsText(id: Uuid, tagsText: String)

  suspend fun findFavourite(id: Uuid): Boolean?

  suspend fun setFavourite(id: Uuid, favourite: Boolean, now: Long): Int

  fun observeFavourite(id: Uuid): Flow<Boolean?>

  fun observeFavouriteIds(): Flow<List<Uuid>>
}

internal interface LibraryItemTables {
  val characters: SearchableItemTable
  val personas: SearchableItemTable
  val lorebooks: SearchableItemTable
  val presets: LibraryItemTable

  fun table(kind: LibraryItemKind): LibraryItemTable = when (kind) {
    LibraryItemKind.Character -> characters
    LibraryItemKind.Persona -> personas
    LibraryItemKind.Lorebook -> lorebooks
    LibraryItemKind.Preset -> presets
  }

  fun searchable(kind: LibraryItemKind): SearchableItemTable? = table(kind) as? SearchableItemTable
}

internal fun libraryItemTables(
  characters: SearchableItemTable,
  personas: SearchableItemTable,
  lorebooks: SearchableItemTable,
  presets: LibraryItemTable,
): LibraryItemTables = object : LibraryItemTables {
  override val characters = characters
  override val personas = personas
  override val lorebooks = lorebooks
  override val presets = presets
}
