package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

internal interface SummaryLeftOutEvents {
  fun onChatPresetChanged(chatId: Uuid)

  fun onPresetSaved(presetId: Uuid)

  object None : SummaryLeftOutEvents {
    override fun onChatPresetChanged(chatId: Uuid) = Unit

    override fun onPresetSaved(presetId: Uuid) = Unit
  }
}
