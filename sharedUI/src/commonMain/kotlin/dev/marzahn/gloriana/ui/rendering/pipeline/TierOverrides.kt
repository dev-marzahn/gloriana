package dev.marzahn.gloriana.ui.rendering.pipeline

import kotlin.uuid.Uuid

enum class TierOverrideSource {
  None,
  Message,
  Chat,
}

interface TierOverrides {
  suspend fun messageOverride(messageId: Uuid): Tier?

  suspend fun chatOverride(chatId: Uuid): Tier?

  companion object {
    val None: TierOverrides = object : TierOverrides {
      override suspend fun messageOverride(messageId: Uuid): Tier? = null

      override suspend fun chatOverride(chatId: Uuid): Tier? = null
    }
  }
}
