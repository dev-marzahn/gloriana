package dev.marzahn.gloriana.logic.tavo

import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

internal actual val tavoArchiveModule: Module = module {
  single { JvmTavoBackupOpener() } bind TavoBackupOpener::class
  single { TavoExtractStore(get()) }
  single(createdAtStart = true) { TavoExtractsSweptAtStart(get(), get()) }
  single { JvmTavoDatabaseOpener(get()) } bind TavoDatabaseOpener::class
}
