package dev.marzahn.gloriana.logic.assets

import org.koin.core.module.Module
import org.koin.dsl.module

internal expect val assetFilesModule: Module

val assetsModule = module {
  includes(assetFilesModule)
  single { AssetWriteLock() }
  single { AvatarPicker(get(), get()) }
}
