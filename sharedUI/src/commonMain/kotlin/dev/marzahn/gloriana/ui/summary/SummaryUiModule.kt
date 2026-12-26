package dev.marzahn.gloriana.ui.summary

import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinExperimentalAPI::class)
internal val summaryUiModule = module {
  single<SummaryRunSource>()
  single<SummaryPageSource>()
  viewModel<SummaryViewModel>()
  navigation<SummaryRoute> { route -> SummaryScreen(route) }
}
