package dev.marzahn.gloriana.logic.presets.storage

import dev.marzahn.gloriana.logic.settings.LibraryDefault
import dev.marzahn.gloriana.logic.settings.LibrarySetting
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.ShippedDefault
import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.logic.storage.ChatsUsing
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import kotlinx.serialization.builtins.serializer
import kotlin.uuid.Uuid

internal val DefaultPresetSetting = LibrarySetting("defaultPreset", Uuid.serializer())

internal const val SHIPPED_PRESET_NAME = "Default"

internal class DefaultPreset(
  database: GlorianaDatabase,
  settings: LibrarySettings,
  dao: PresetDao,
  writes: PresetWrites,
  chats: ChatsUsing,
) {
  val shipped = ShippedDefault(
    database,
    LibraryDefault(database, settings, DefaultPresetSetting, dao),
    dao,
    writes,
    chats,
    ChatSetting.Preset,
  )
}
