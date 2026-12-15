package dev.marzahn.gloriana.logic.folders

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import org.koin.dsl.module

val foldersModule = module {
  single { get<GlorianaDatabase>().folderDao() }
  single { FolderRepository(get(), get(), get(), get(), get(), get()) }
}
