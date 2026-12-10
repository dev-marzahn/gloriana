package dev.marzahn.gloriana.ui.rendering.pipeline

import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.logic.rendering.storage.TierOverrideRepository
import kotlin.uuid.Uuid

internal class RepositoryTierOverrides(
  private val repository: TierOverrideRepository,
) : TierOverrides {
  override suspend fun messageOverride(messageId: Uuid): Tier? =
    repository.messageOverride(messageId)?.toTier()

  override suspend fun chatOverride(chatId: Uuid): Tier? =
    repository.chatOverride(chatId)?.toTier()
}

internal fun RenderingTier.toTier(): Tier = when (this) {
  RenderingTier.Native -> Tier.Native
  RenderingTier.Web -> Tier.Web
}
