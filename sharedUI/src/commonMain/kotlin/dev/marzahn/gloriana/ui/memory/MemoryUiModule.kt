package dev.marzahn.gloriana.ui.memory

import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinExperimentalAPI::class)
internal val memoryUiModule = module {
  single<MemoryPageSource>()
  viewModel<MemoryViewModel>()
  navigation<MemoryRoute> { route -> MemoryScreen(route) }
}
