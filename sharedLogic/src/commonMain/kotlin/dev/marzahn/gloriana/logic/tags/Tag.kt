package dev.marzahn.gloriana.logic.tags

import dev.marzahn.gloriana.logic.storage.nameKey
import kotlin.uuid.Uuid

data class Tag(
  val id: Uuid,
  val name: String,
)

data class TagWithCount(
  val tag: Tag,
  val count: Int,
)

sealed interface TagCreateResult {
  data class Created(val tag: Tag) : TagCreateResult

  data object EmptyName : TagCreateResult

  data object NameTaken : TagCreateResult
}

sealed interface TagFindOrCreateResult {
  data class Found(val tag: Tag) : TagFindOrCreateResult

  data object EmptyName : TagFindOrCreateResult
}

sealed interface TagRenameResult {
  data class Renamed(val tag: Tag) : TagRenameResult

  data object EmptyName : TagRenameResult

  data object NameTaken : TagRenameResult

  data object Gone : TagRenameResult
}

sealed interface TagAttachResult {
  data object Attached : TagAttachResult

  data object TagGone : TagAttachResult

  data object ItemGone : TagAttachResult
}

internal fun normaliseTagName(raw: String): String = raw.trim { it.isWhitespace() }

internal fun tagKey(raw: String): String = nameKey(normaliseTagName(raw))

internal fun denormalisedTagsText(tagNames: List<String>): String = tagNames.sortedBy(::nameKey).joinToString(" ")
