package dev.marzahn.gloriana.logic.characters.storage

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions

internal const val CHARACTERS_FTS_TABLE = "characters_fts"

@Fts4(
  contentEntity = CharacterEntity::class,
  tokenizer = FtsOptions.TOKENIZER_UNICODE61,
  tokenizerArgs = ["remove_diacritics=1"],
)
@Entity(tableName = CHARACTERS_FTS_TABLE)
internal data class CharacterFtsEntity(
  val name: String,
  val creator: String,
  val tagsText: String,
  val description: String,
  val creatorNotes: String,
)
