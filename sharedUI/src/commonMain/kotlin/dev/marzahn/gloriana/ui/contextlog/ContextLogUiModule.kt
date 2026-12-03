package dev.marzahn.gloriana.ui.contextlog

import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinExperimentalAPI::class)
internal val contextLogUiModule = module {
  single<ContextLogReader> { ContextLogReader(get<ContextLogs>()::log) }
  single<LogFailureReader> { HeldOrRestartWords(get(), get(), get()) }
  viewModel<ContextLogsViewModel>()
  viewModel<ContextLogViewModel>()
  navigation<ContextLogsRoute> { route -> ContextLogsScreen(route) }
  navigation<ContextLogRoute> { route -> ContextLogScreen(route) }
}
