package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.chat.ChatRepository
import org.koin.dsl.module

internal val sillyTavernImportModule = module {
  single {
    SillyTavernStores(
      cardReader = get(),
      cardMatches = get(),
      cardSaver = get(),
      characterLookup = get(),
      personas = get(),
      lorebooks = get(),
      presets = get(),
      presetImport = get(),
      presetReader = get(),
      regexSets = get(),
      chatDefaults = get<ChatRepository>()::newChatDefaults,
      chatImport = get(),
      ids = get(),
    )
  }
  single { SillyTavernDirectoryImporter(get()) }
}
