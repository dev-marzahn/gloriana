package dev.marzahn.gloriana.logic.characters.storage

import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.assets.AssetReferences

internal class CharacterAssetReferences(private val dao: CharacterDao) : AssetReferences {
  override suspend fun referencedHashes(): Set<AssetHash> =
    dao.storedHashes().mapNotNull(AssetHash::parsedOrNull).toSet()
}
