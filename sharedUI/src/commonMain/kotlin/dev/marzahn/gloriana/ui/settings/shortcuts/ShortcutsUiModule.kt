package dev.marzahn.gloriana.ui.settings.shortcuts

import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinExperimentalAPI::class)
val shortcutsUiModule = module {
  single<ShortcutSessions>()
  single<ShortcutCommands>()
  viewModel<ShortcutButtonsViewModel>()
  viewModel<ShortcutButtonViewModel>()
  navigation<ShortcutButtonsRoute> { ShortcutButtonsScreen() }
  navigation<ShortcutButtonRoute.Saved> { route -> ShortcutButtonScreen(route) }
  navigation<ShortcutButtonRoute.New> { route -> ShortcutButtonScreen(route) }
}
