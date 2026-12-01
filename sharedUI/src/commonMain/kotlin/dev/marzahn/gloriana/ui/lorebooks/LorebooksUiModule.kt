package dev.marzahn.gloriana.ui.lorebooks

import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinExperimentalAPI::class)
val lorebooksUiModule = module {
  single<LorebookSessions>()
  single<LorebookCommands>()
  single<LorebookExports>()
  viewModel<LorebooksViewModel>()
  viewModel<LorebookViewModel>()
  navigation<LorebookRoute> { route -> LorebookScreen(route) }
  navigation<NewLorebookRoute> { route -> LorebookScreen(route) }
  navigation<LorebookEntryRoute> { route -> LorebookEntryPlaceholder(route) }
}
