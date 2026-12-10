package dev.marzahn.gloriana.logic.personas.storage

import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.assets.AssetReferences

internal class PersonaAssetReferences(private val dao: PersonaDao) : AssetReferences {
  override suspend fun referencedHashes(): Set<AssetHash> =
    dao.storedAvatarHashes().mapNotNull(AssetHash::parsedOrNull).toSet()
}
