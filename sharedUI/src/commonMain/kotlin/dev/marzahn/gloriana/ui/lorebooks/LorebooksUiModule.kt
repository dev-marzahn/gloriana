package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.ui.lorebooks.entry.FilterCharactersViewModel
import dev.marzahn.gloriana.ui.lorebooks.entry.LorebookEntryScreen
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.factory
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinExperimentalAPI::class)
val lorebooksUiModule = module {
  single<LorebookSessions>()
  single<LorebookCommands>()
  single<LorebookExports>()
  single<LorebookListReads>()
  factory<LorebookPageStates>()
  viewModel<LorebooksViewModel>()
  viewModel<LorebookViewModel>()
  navigation<LorebookRoute> { route -> LorebookScreen(route) }
  navigation<NewLorebookRoute> { route -> LorebookScreen(route) }
  viewModel<FilterCharactersViewModel>()
  navigation<LorebookEntryRoute> { route -> LorebookEntryScreen(route) }
}
