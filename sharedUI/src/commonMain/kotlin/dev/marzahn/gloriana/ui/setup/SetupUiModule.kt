package dev.marzahn.gloriana.ui.setup

import org.koin.dsl.module
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

val setupUiModule = module {
  single<FirstSetup>()
  single<SetupLibraryReads>()
  viewModel<SetupViewModel>()
}
