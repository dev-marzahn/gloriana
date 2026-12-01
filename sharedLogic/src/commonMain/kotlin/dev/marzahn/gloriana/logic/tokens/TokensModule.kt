package dev.marzahn.gloriana.logic.tokens

import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

internal expect val encodedTokensModule: Module

val tokensModule = module {
  includes(encodedTokensModule)
  single { LocalTokenCounter(get()) } bind TokenCounter::class
}
