package dev.marzahn.gloriana.logic.presets.storage

import dev.marzahn.gloriana.logic.presets.file.PresetFileRead
import dev.marzahn.gloriana.logic.presets.file.PresetJsonReader
import dev.marzahn.gloriana.logic.settings.LibraryDefault
import dev.marzahn.gloriana.logic.settings.LibrarySetting
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.ShippedDefault
import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.logic.storage.ChatsUsing
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.logic.storage.StoredJson
import kotlinx.serialization.builtins.serializer
import kotlin.uuid.Uuid

internal val DefaultPresetSetting = LibrarySetting("defaultPreset", Uuid.serializer())

internal const val SHIPPED_PRESET_NAME = "Default"

internal val shippedPresetSourceJson: String by lazy {
  StoredJson.encodeToString(readShippedPreset { Uuid.NIL }.source)
}

internal fun readShippedPreset(ids: IdFactory): PresetFileRead.Read {
  val shipped = PresetJsonReader(ids).read(SHIPPED_PRESET_JSON)
  check(shipped is PresetFileRead.Read) { "The shipped Preset reads as $shipped" }
  return shipped
}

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
