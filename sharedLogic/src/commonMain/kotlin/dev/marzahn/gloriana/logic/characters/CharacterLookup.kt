package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.characters.storage.CharacterDao
import dev.marzahn.gloriana.logic.characters.storage.CharacterNameRow
import dev.marzahn.gloriana.logic.characters.storage.stored
import kotlin.uuid.Uuid

class CharacterLookup internal constructor(private val dao: CharacterDao) {
  suspend fun character(id: Uuid): StoredCharacter? = dao.rows(id)?.stored()

  suspend fun exists(id: Uuid): Boolean = dao.exists(id)

  internal suspend fun names(): List<CharacterNameRow> = dao.names()
}
