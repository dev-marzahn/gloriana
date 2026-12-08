package dev.marzahn.gloriana.logic.tavo

import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

internal actual val tavoArchiveModule: Module = module {
  single { JvmTavoBackupOpener() } bind TavoBackupOpener::class
}
