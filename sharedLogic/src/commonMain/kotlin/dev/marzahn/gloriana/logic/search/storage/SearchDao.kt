package dev.marzahn.gloriana.logic.search.storage

import androidx.room.Dao
import androidx.room.RawQuery
import androidx.room.RoomRawQuery
import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import kotlin.uuid.Uuid

internal data class CharacterSearchRow(
  val id: Uuid,
  val name: String,
  val avatarHash: String?,
  val creator: String,
  val characterVersion: String,
) {
  fun toSummary() = CharacterSummary(
    id = id,
    name = name,
    avatar = avatarHash?.let(AssetHash::parsedOrNull),
    creator = creator,
    characterVersion = characterVersion,
  )
}

internal data class LorebookSearchRow(
  val id: Uuid,
  val name: String,
  val global: Boolean,
  val entryCount: Int,
) {
  fun toItem() = LorebookItem(id = id, name = name, global = global, entryCount = entryCount)
}

internal data class ChatSearchMatchRow(
  val id: Uuid,
  val matchedCharacterName: String?,
  val matchedSummaryText: String?,
)

@Dao
internal interface SearchDao {
  @RawQuery
  suspend fun characters(query: RoomRawQuery): List<CharacterSearchRow>

  @RawQuery
  suspend fun personaIds(query: RoomRawQuery): List<Uuid>

  @RawQuery
  suspend fun lorebooks(query: RoomRawQuery): List<LorebookSearchRow>

  @RawQuery
  suspend fun chatMatches(query: RoomRawQuery): List<ChatSearchMatchRow>

  @RawQuery
  suspend fun count(query: RoomRawQuery): Int
}
