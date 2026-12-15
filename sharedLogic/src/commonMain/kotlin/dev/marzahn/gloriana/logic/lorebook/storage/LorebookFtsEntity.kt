package dev.marzahn.gloriana.logic.lorebook.storage

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions

internal const val LOREBOOKS_FTS_TABLE = "lorebooks_fts"

@Fts4(
  contentEntity = LorebookEntity::class,
  tokenizer = FtsOptions.TOKENIZER_UNICODE61,
  tokenizerArgs = ["remove_diacritics=1"],
)
@Entity(tableName = LOREBOOKS_FTS_TABLE)
internal data class LorebookFtsEntity(
  val name: String,
  val tagsText: String,
)
