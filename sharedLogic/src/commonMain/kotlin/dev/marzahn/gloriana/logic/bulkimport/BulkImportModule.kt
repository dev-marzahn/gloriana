package dev.marzahn.gloriana.logic.bulkimport

import org.koin.dsl.module

val bulkImportModule = module {
  includes(bulkImportPlatformModule)
  single { BulkFileClassifier(get(), get(), get(), get()) }
  single { BulkWriterStores(get(), get(), get(), get(), get(), get(), get(), get()) }
  single { BulkImporter(get(), get(), get(), get()) }
  single { BulkImports(get(), get(), get()) }
}
