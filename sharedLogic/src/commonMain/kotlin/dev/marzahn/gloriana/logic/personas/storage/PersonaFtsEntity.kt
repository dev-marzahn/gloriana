package dev.marzahn.gloriana.logic.personas.storage

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions

internal const val PERSONAS_FTS_TABLE = "personas_fts"

@Fts4(
  contentEntity = PersonaEntity::class,
  tokenizer = FtsOptions.TOKENIZER_UNICODE61,
  tokenizerArgs = ["remove_diacritics=1"],
)
@Entity(tableName = PERSONAS_FTS_TABLE)
internal data class PersonaFtsEntity(
  val name: String,
  val description: String,
  val tagsText: String,
)
