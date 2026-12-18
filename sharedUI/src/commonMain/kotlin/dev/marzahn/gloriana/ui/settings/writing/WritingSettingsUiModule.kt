package dev.marzahn.gloriana.ui.settings.writing

import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinExperimentalAPI::class)
val writingSettingsUiModule = module {
  single<WritingSettingsSessions>()
  viewModel<WritingSettingsViewModel>()
  navigation<WritingSettingsRoute> { WritingSettingsScreen() }
}
