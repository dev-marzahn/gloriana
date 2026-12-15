package dev.marzahn.gloriana.logic.characters.storage

import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.AssetSource
import dev.marzahn.gloriana.logic.characters.CharacterAsset
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.characters.FileLorebook
import dev.marzahn.gloriana.logic.characters.KeptCardFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.storage.StoredJson
import kotlin.uuid.Uuid

private val UNICODE_WHITE_SPACE = setOf(
  0x0020, 0x0085, 0x00A0, 0x1680, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000,
) + (0x0009..0x000D) + (0x2000..0x200A)

internal fun matchKey(value: String): String = value.trim { it.code in UNICODE_WHITE_SPACE }

internal data class CharacterRowContent(
  val fields: CharacterFields,
  val avatar: AssetHash?,
  val pronouns: Pronouns,
  val kept: KeptCardFields,
  val cardJson: String,
)

internal data class CharacterContent(
  val row: CharacterRowContent,
  val assets: List<CharacterAsset>,
  val lorebook: FileLorebook?,
  val tags: List<String>,
  val folderId: Uuid? = null,
)

internal sealed interface TagsEdit {
  data object Keep : TagsEdit

  data class Replace(val names: List<String>) : TagsEdit
}

internal data class CharacterEditContent(
  val row: CharacterRowContent,
  val tags: TagsEdit,
)

internal data class RowStamp(
  val id: Uuid,
  val importedAt: Long,
  val updatedAt: Long,
  val cardLorebookNone: Boolean = false,
  val folderId: Uuid? = null,
  val favourite: Boolean = false,
  val tagsText: String = "",
)

internal fun CharacterRowContent.toEntity(stamp: RowStamp) = CharacterEntity(
  id = stamp.id,
  name = fields.name,
  nickname = fields.nickname,
  description = fields.description,
  personality = fields.personality,
  scenario = fields.scenario,
  firstMessage = fields.firstMessage,
  exampleMessages = fields.exampleMessages,
  creator = fields.creator,
  characterVersion = fields.characterVersion,
  creatorNotes = fields.creatorNotes,
  systemPrompt = fields.systemPrompt,
  postHistoryInstructions = fields.postHistoryInstructions,
  characterNote = fields.characterNote,
  pronouns = pronouns,
  avatarHash = avatar?.hex,
  keptFields = StoredJson.encodeToString(kept),
  cardJson = cardJson,
  nameKey = matchKey(fields.name),
  creatorKey = matchKey(fields.creator),
  importedAt = stamp.importedAt,
  updatedAt = stamp.updatedAt,
  cardLorebookNone = stamp.cardLorebookNone,
  folderId = stamp.folderId,
  favourite = stamp.favourite,
  tagsText = stamp.tagsText,
)

internal fun CharacterFields.greetingRows(characterId: Uuid, updatedAt: Long, newId: () -> Uuid) =
  alternateGreetings.mapIndexed { position, text ->
    CharacterGreetingEntity(newId(), characterId, GreetingKind.Alternate.stored, position, text, updatedAt)
  } + groupOnlyGreetings.mapIndexed { position, text ->
    CharacterGreetingEntity(newId(), characterId, GreetingKind.GroupOnly.stored, position, text, updatedAt)
  }

internal fun List<CharacterAsset>.assetRows(characterId: Uuid, updatedAt: Long, newId: () -> Uuid) =
  mapIndexed { position, asset ->
    val source = asset.source
    CharacterAssetEntity(
      id = newId(),
      characterId = characterId,
      position = position,
      type = asset.type,
      name = asset.name,
      extension = asset.extension,
      hash = (source as? AssetSource.Stored)?.hash?.hex,
      uri = (source as? AssetSource.Uri)?.uri,
      otherKeys = StoredJson.encodeToString(asset.otherKeys),
      updatedAt = updatedAt,
    )
  }

internal fun CharacterSummaryRow.toSummary() =
  CharacterSummary(id, name, avatarHash?.let(AssetHash::parsedOrNull), creator, characterVersion)
