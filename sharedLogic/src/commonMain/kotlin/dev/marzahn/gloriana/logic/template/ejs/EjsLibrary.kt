package dev.marzahn.gloriana.logic.template.ejs

import org.koin.core.module.Module
import org.koin.dsl.module

fun interface EjsLibrary {
  fun source(): String
}

internal expect val ejsLibraryModule: Module

val ejsModule = module {
  includes(ejsLibraryModule)
  single { EjsRenderer(get(), get()) }
}
