package dev.marzahn.gloriana.ui.janitor

import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinExperimentalAPI::class)
internal val janitorUiModule = module {
  single<JanitorImports>()
  viewModel<JanitorBrowseViewModel>()
  navigation<JanitorBrowseRoute> { JanitorBrowseScreen() }
  navigation<JanitorSignInRoute> { JanitorSignInRouteScreen() }
}
