package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.chat.ChatRepository
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

internal val sillyTavernImportModule = module {
  single { SillyTavernReader(get(), get(), get()) }
  singleOf(::SillyTavernCharacterImporter)
  singleOf(::SillyTavernPersonaImporter)
  singleOf(::SillyTavernLibraryImporter)
  single { SillyTavernChatImporter(get(), get<ChatRepository>()::newChatDefaults, get()) }
  singleOf(::SillyTavernDirectoryImporter)
}
