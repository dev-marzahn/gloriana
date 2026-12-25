package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.importing.keyedLibraryModule
import dev.marzahn.gloriana.logic.sillytavern.sillyTavernImportModule
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val bulkImportModule = module {
  includes(bulkImportPlatformModule, keyedLibraryModule, sillyTavernImportModule)
  singleOf(::BulkFileClassifier)
  singleOf(::BatchTransactionRunner)
  single { BulkSourceOpener(get()) }
  single { BulkEntryReader(get()) }
  single { BulkPipeline(get(), get(), get(), get(), get()) }
  singleOf(::BulkImporter)
  singleOf(::BulkImports)
}
