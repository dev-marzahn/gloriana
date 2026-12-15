package dev.marzahn.gloriana.logic.search

import dev.marzahn.gloriana.logic.chat.ChatSummary
import kotlin.uuid.Uuid

enum class CharacterSort {
  NewestFirst,
  Name,
  LastChatted,
}

enum class PersonaSort {
  YourOrder,
  NewestFirst,
  Name,
  LastChatted,
}

enum class LorebookSort {
  NewestFirst,
  Name,
  LastChatted,
}

data class CharacterSearchQuery(
  val text: String = "",
  val includeTagIds: Set<Uuid> = emptySet(),
  val excludeTagIds: Set<Uuid> = emptySet(),
  val folderId: Uuid? = null,
  val favouritesOnly: Boolean = false,
  val hasLorebook: Boolean = false,
  val sort: CharacterSort = CharacterSort.NewestFirst,
)

data class PersonaSearchQuery(
  val text: String = "",
  val includeTagIds: Set<Uuid> = emptySet(),
  val excludeTagIds: Set<Uuid> = emptySet(),
  val folderId: Uuid? = null,
  val favouritesOnly: Boolean = false,
  val hasLorebook: Boolean = false,
  val sort: PersonaSort = PersonaSort.YourOrder,
)

data class LorebookSearchQuery(
  val text: String = "",
  val includeTagIds: Set<Uuid> = emptySet(),
  val excludeTagIds: Set<Uuid> = emptySet(),
  val folderId: Uuid? = null,
  val favouritesOnly: Boolean = false,
  val sort: LorebookSort = LorebookSort.NewestFirst,
)

data class ChatSearchQuery(
  val text: String = "",
  val characterId: Uuid? = null,
)

data class ChatSearchHit(
  val chat: ChatSummary,
  val matchedCharacterName: String? = null,
  val matchedSummaryText: String? = null,
)
