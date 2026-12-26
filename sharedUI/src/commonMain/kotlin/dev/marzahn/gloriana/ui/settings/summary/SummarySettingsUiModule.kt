package dev.marzahn.gloriana.ui.settings.summary

import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinExperimentalAPI::class)
val summarySettingsUiModule = module {
  single<SummarySettingsSessions>()
  viewModel<SummarySettingsViewModel>()
  navigation<SummarySettingsRoute> { route -> SummarySettingsScreen(route) }
}
