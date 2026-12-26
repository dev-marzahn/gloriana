package dev.marzahn.gloriana.ui.settings

import org.koin.dsl.module
import org.koin.plugin.module.dsl.factory
import org.koin.plugin.module.dsl.single

val settingsUiModule = module {
  factory<SettingsPreferences>()
  single<SettingsImports>()
}
