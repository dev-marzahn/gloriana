package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLastChattedRow
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookPlaceRow
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookPlacesDao
import dev.marzahn.gloriana.logic.search.LorebookSort
import dev.marzahn.gloriana.logic.storage.nameThenIdComparator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

data class LorebookPlaces(
  val characters: List<String>,
  val personas: List<String>,
  val chats: Int,
  val exportedBy: List<String>,
) {
  val isEmpty: Boolean get() = characters.isEmpty() && personas.isEmpty() && chats == 0

  companion object {
    val Nowhere = LorebookPlaces(emptyList(), emptyList(), 0, emptyList())
  }
}

data class ListedLorebook(val item: LorebookItem, val places: LorebookPlaces)

class LorebookPlacesReads internal constructor(private val dao: LorebookPlacesDao) {
  fun newestFirst(): Flow<List<ListedLorebook>> =
    dao.observeNewestFirst().map { rows -> rows.map { it.toItem() } }.withPlaces()

  fun lorebookCount(): Flow<Int> = dao.observeCount()

  fun placesByLorebook(): Flow<Map<Uuid, LorebookPlaces>> = dao.observeAll().map { places ->
    places.groupBy { it.attachment.lorebookId }.mapValues { (_, rows) -> rows.toPlaces() }
  }

  fun inFolder(folderId: Uuid?, sort: LorebookSort): Flow<List<ListedLorebook>> =
    folderItems(folderId, sort).withPlaces()

  private fun folderItems(folderId: Uuid?, sort: LorebookSort): Flow<List<LorebookItem>> = when (sort) {
    LorebookSort.NewestFirst -> dao.observeInFolderNewest(folderId).map { rows -> rows.map { it.toItem() } }
    LorebookSort.Name -> dao.observeInFolder(folderId).map { rows ->
      rows.map { it.toItem() }.sortedWith(nameThenIdComparator(LorebookItem::name, LorebookItem::id))
    }
    LorebookSort.LastChatted -> dao.observeInFolderWithLastChatted(folderId).map { rows ->
      val byName = nameThenIdComparator<LorebookLastChattedRow>({ it.item.name }, { it.item.id })
      rows.sortedWith(
        compareBy<LorebookLastChattedRow> { it.lastChattedAt == null }
          .thenByDescending { it.lastChattedAt }
          .then(byName),
      ).map { it.item.toItem() }
    }
  }

  private fun Flow<List<LorebookItem>>.withPlaces(): Flow<List<ListedLorebook>> =
    combine(this, placesByLorebook()) { items, byLorebook ->
      items.map { item -> ListedLorebook(item, byLorebook[item.id] ?: LorebookPlaces.Nowhere) }
    }

  suspend fun idsNewestFirst(): List<Uuid> = dao.idsNewestFirst()

  fun of(lorebookId: Uuid): Flow<LorebookPlaces> = dao.observeOf(lorebookId).map { it.toPlaces() }
}

private fun List<LorebookPlaceRow>.toPlaces(): LorebookPlaces {
  val named = { kind: (AttachTarget) -> Boolean -> filter { kind(it.attachment.target) }.mapNotNull { it.name } }
  return LorebookPlaces(
    characters = named { it is AttachTarget.Character },
    personas = named { it is AttachTarget.Persona },
    chats = count { it.attachment.target is AttachTarget.Chat },
    exportedBy = filter { it.exportsWithIt }.mapNotNull { it.name },
  )
}
