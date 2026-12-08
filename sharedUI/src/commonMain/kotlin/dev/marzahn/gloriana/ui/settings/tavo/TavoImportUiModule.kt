package dev.marzahn.gloriana.ui.settings.tavo

import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinExperimentalAPI::class)
val tavoImportUiModule = module {
  single<TavoImportCoordinator>()
  viewModel<TavoImportViewModel>()
  navigation<TavoImportRoute> { TavoImportScreen() }
}
