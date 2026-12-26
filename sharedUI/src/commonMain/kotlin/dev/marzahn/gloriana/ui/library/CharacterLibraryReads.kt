package dev.marzahn.gloriana.ui.library

import androidx.paging.map
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.search.CharacterSearchQuery
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.logic.search.LibrarySearch
import dev.marzahn.gloriana.ui.folders.LibrarySearchController
import dev.marzahn.gloriana.ui.state.StoredReads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class CharacterLibraryReads(
  private val repository: CharacterRepository,
  private val search: LibrarySearch,
  private val folders: FolderRepository,
  private val assets: AssetFiles,
) {
  private val reads = StoredReads.states<BrowseListing>(BrowseListing.Loading, BrowseListing.Failed)

  fun retry() = reads.retry()

  fun searches(queries: Flow<CharacterSearchQuery?>, favouriteIds: Flow<Set<Uuid>>, scope: CoroutineScope) =
    LibrarySearchController(
      queries = queries,
      scope = scope,
      pagesOf = search::characters,
      countOf = search::characterCount,
      enrich = { pages ->
        pages.combine(favouriteIds) { found, favourites -> found.map { tileOf(it, it.id in favourites) } }
      },
    )

  @OptIn(ExperimentalCoroutinesApi::class)
  internal fun browse(
    openFolderId: Flow<Uuid?>,
    sort: Flow<CharacterSort>,
    favouriteIds: Flow<Set<Uuid>>,
  ): Flow<BrowseListing> = reads.follow(key = Unit) {
    combine(openFolderId, sort, ::Pair).flatMapLatest { (folderId, currentSort) ->
      combine(
        repository.charactersInFolder(folderId, currentSort),
        repository.characterCount(),
        folders.folders(LibraryItemKind.Character),
        folders.directItemCounts(LibraryItemKind.Character),
        favouriteIds,
      ) { characters, total, allFolders, itemCounts, favourites ->
        BrowseListing.Loaded(characters.map { tileOf(it, it.id in favourites) }, total, allFolders, itemCounts)
      }
    }
  }

  fun preview(id: Uuid): Flow<PreviewRead?> = repository.storedCharacter(id).map { stored ->
    when (stored) {
      null -> null
      is StoredCharacter.Unreadable -> PreviewRead.Unreadable
      is StoredCharacter.Readable -> PreviewRead.Shown(previewOf(stored.character))
    }
  }

  private fun tileOf(summary: CharacterSummary, favourite: Boolean) = CharacterTile(
    id = summary.id,
    name = summary.name,
    avatarPath = summary.avatar?.let(assets::pathOf),
    favourite = favourite,
  )

  private fun previewOf(character: Character) = CharacterPreview(
    id = character.id,
    name = character.fields.name,
    avatarPath = character.avatar?.let(assets::pathOf),
    creator = character.fields.creator,
    version = character.fields.characterVersion,
    description = character.fields.description,
  )
}
