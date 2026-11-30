package dev.marzahn.gloriana.logic.personas.storage

import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.settings.LibraryDefault
import dev.marzahn.gloriana.logic.settings.LibrarySetting
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.ShippedDefault
import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.logic.storage.ChatsUsing
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import kotlinx.serialization.builtins.serializer
import kotlin.uuid.Uuid

internal val DefaultPersonaSetting = LibrarySetting("defaultPersona", Uuid.serializer())

internal val ShippedPersona = PersonaFields(name = "User")

internal class DefaultPersona(
  database: GlorianaDatabase,
  settings: LibrarySettings,
  dao: PersonaDao,
  writes: PersonaWrites,
  chats: ChatsUsing,
) {
  val shipped = ShippedDefault(
    database,
    LibraryDefault(database, settings, DefaultPersonaSetting, dao),
    dao,
    writes,
    chats,
    ChatSetting.Persona,
  )
}
