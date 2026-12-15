package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.characters.storage.CharacterDao
import dev.marzahn.gloriana.logic.characters.storage.CharacterNameRow
import dev.marzahn.gloriana.logic.characters.storage.matchKey
import dev.marzahn.gloriana.logic.characters.storage.stored
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.storage.TagLinkStore
import kotlin.uuid.Uuid

class CharacterLookup internal constructor(
  private val dao: CharacterDao,
  private val tags: TagLinkStore,
) {
  suspend fun character(id: Uuid): StoredCharacter? =
    dao.rows(id)?.stored(tags.tagNamesOf(LibraryItemKind.Character, id))

  suspend fun exists(id: Uuid): Boolean = dao.exists(id)

  internal suspend fun names(): List<CharacterNameRow> = dao.names()

  internal suspend fun findMatchId(name: String, creator: String): Uuid? =
    dao.lastImportedMatch(matchKey(name), matchKey(creator))?.id
}
