package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.ui.chats.ChatRegexPanelSlot
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.factory
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

@OptIn(KoinExperimentalAPI::class)
val regexSetsUiModule = module {
  single<RegexSetSessions>()
  single<RegexSetCommands>()
  single<RegexSetExports>()
  single<RegexSetImports>()
  single<RegexSetJsonAppend>()
  factory<RegexSetPageStates>()
  single<ChatRegexSetEdits>()
  single<ChatRegexSetsSlot>() bind ChatRegexPanelSlot::class
  viewModel<RegexSetsViewModel>()
  viewModel<RegexSetViewModel>()
  navigation<RegexSetRoute> { route -> RegexSetScreen(route) }
  navigation<NewRegexSetRoute> { route -> RegexSetScreen(route) }
  navigation<RegexReplacementRoute> { route -> RegexReplacementScreen(route) }
}
