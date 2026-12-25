package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.sillytavern.sillyTavernImportModule
import org.koin.dsl.module

val bulkImportModule = module {
  includes(bulkImportPlatformModule, sillyTavernImportModule)
  single { BulkFileClassifier(get(), get(), get(), get()) }
  single { BulkWriterStores(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
  single { BulkImporter(get(), get(), get(), get(), get()) }
  single { BulkImports(get(), get(), get()) }
}
