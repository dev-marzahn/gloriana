package dev.marzahn.gloriana.logic.prompt.macros

import org.koin.core.module.Module
import org.koin.dsl.module

internal expect val macroMomentsModule: Module

val macrosModule = module {
  includes(macroMomentsModule)
}
