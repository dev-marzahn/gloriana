package dev.marzahn.gloriana.logic.images

import org.koin.core.module.Module
import org.koin.dsl.module

internal expect val imageHttpModule: Module

val imagesModule = module {
  includes(imageHttpModule)
  single { ImageLoading(get()) }
}
