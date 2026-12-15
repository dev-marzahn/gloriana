package dev.marzahn.gloriana.logic.assets

import dev.marzahn.gloriana.logic.characters.files.JvmAvatarFiles
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

internal actual val assetFilesModule: Module = module {
  single { AssetStore(get()) } bind AssetFiles::class
  single { JvmAvatarFiles(get()) } bind AvatarFiles::class
  single { AssetPurge(get(), get(), getAll(), get(), get()) }
}
