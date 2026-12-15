package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.assets.AssetPurgeAtStart
import dev.marzahn.gloriana.logic.characters.files.JvmCardReader
import dev.marzahn.gloriana.logic.characters.files.JvmCardWriter
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

internal actual val cardFilesModule: Module = module {
  single { JvmCardReader(get(), get()) } bind CardReader::class
  single { JvmCardWriter(get(), get()) } bind CardWriter::class
  single { DebugImportHold(get()) } bind ImportHold::class
  single(createdAtStart = true) { AssetPurgeAtStart(get(), get(), get(), get()) }
}
