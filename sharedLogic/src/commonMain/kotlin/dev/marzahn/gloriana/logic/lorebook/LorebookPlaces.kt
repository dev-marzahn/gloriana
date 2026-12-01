package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.lorebook.storage.LorebookPlaceRow
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookPlacesDao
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
    combine(dao.observeNewestFirst(), dao.observeAll()) { items, places ->
      val byLorebook = places.groupBy { it.attachment.lorebookId }
      items.map { row -> ListedLorebook(row.toItem(), byLorebook[row.id].orEmpty().toPlaces()) }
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
