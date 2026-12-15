package dev.marzahn.gloriana.logic.characters.storage

import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.AssetSource
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterAsset
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.KeptCardFields
import dev.marzahn.gloriana.logic.characters.StoredCard
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.characters.StoredKeptFields
import dev.marzahn.gloriana.logic.json.decodedOrNull
import dev.marzahn.gloriana.logic.storage.StoredJson
import kotlinx.serialization.json.JsonObject

internal fun CharacterRows.stored(tags: List<String>): StoredCharacter =
  readCharacter(tags)?.let(StoredCharacter::Readable) ?: StoredCharacter.Unreadable(character.name)

internal fun CharacterRows.storedCard(tags: List<String>): StoredCard? {
  val read = readCharacter(tags)
  val verbatim = StoredJson.decodedOrNull<JsonObject>(character.cardJson)
  return if (read == null || verbatim == null) null else StoredCard(read, verbatim)
}

internal fun CharacterRows.isReadable(): Boolean {
  val avatarHex = character.avatarHash
  val avatarUnreadable = avatarHex != null && AssetHash.parsedOrNull(avatarHex) == null
  return !avatarUnreadable && decodedGreetings() != null && decodedAssets() != null
}

private fun CharacterRows.readCharacter(tags: List<String>): Character? {
  val greetingTexts = decodedGreetings()
  val storedAssets = decodedAssets()
  val avatarHex = character.avatarHash
  val avatar = avatarHex?.let(AssetHash::parsedOrNull)
  val avatarUnreadable = avatarHex != null && avatar == null
  return if (greetingTexts == null || storedAssets == null || avatarUnreadable) {
    null
  } else {
    toCharacter(greetingTexts, storedAssets, avatar, tags)
  }
}

private class GreetingTexts(val alternate: List<String>, val groupOnly: List<String>)

private fun CharacterRows.decodedGreetings(): GreetingTexts? {
  val byKind = greetings.sortedBy { it.position }.groupBy(
    keySelector = { GreetingKind.ofStored(it.kind) ?: return null },
    valueTransform = { it.text },
  )
  return GreetingTexts(byKind[GreetingKind.Alternate].orEmpty(), byKind[GreetingKind.GroupOnly].orEmpty())
}

private fun CharacterRows.decodedAssets(): List<CharacterAsset>? =
  assets.sortedBy { it.position }.map { it.toAsset() ?: return null }

private fun CharacterRows.toCharacter(
  greetingTexts: GreetingTexts,
  storedAssets: List<CharacterAsset>,
  avatar: AssetHash?,
  tags: List<String>,
): Character {
  val row = character
  return Character(
    id = row.id,
    importedAt = row.importedAt,
    fields = CharacterFields(
      name = row.name,
      nickname = row.nickname,
      description = row.description,
      personality = row.personality,
      scenario = row.scenario,
      firstMessage = row.firstMessage,
      alternateGreetings = greetingTexts.alternate,
      groupOnlyGreetings = greetingTexts.groupOnly,
      exampleMessages = row.exampleMessages,
      creator = row.creator,
      characterVersion = row.characterVersion,
      creatorNotes = row.creatorNotes,
      systemPrompt = row.systemPrompt,
      postHistoryInstructions = row.postHistoryInstructions,
      characterNote = row.characterNote,
    ),
    avatar = avatar,
    assets = storedAssets,
    pronouns = row.pronouns,
    keptFields = StoredJson.decodedOrNull<KeptCardFields>(row.keptFields)
      ?.let(StoredKeptFields::Readable)
      ?: StoredKeptFields.Unreadable,
    tags = tags,
  )
}

private fun CharacterAssetEntity.toAsset(): CharacterAsset? {
  val keys = StoredJson.decodedOrNull<JsonObject>(otherKeys)
  val source = storedSource()
  return if (keys == null || source == null) null else CharacterAsset(type, name, extension, source, keys)
}

private fun CharacterAssetEntity.storedSource(): AssetSource? = when {
  hash != null -> AssetHash.parsedOrNull(hash)?.let(AssetSource::Stored)
  uri != null -> AssetSource.Uri(uri)
  else -> AssetSource.Unnamed
}
