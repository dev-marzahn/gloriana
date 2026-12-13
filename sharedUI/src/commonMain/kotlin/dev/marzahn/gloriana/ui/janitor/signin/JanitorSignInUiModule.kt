package dev.marzahn.gloriana.ui.janitor.signin

import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.plugin.module.dsl.viewModel

internal val janitorSignInUiModule: Module = module {
  single<JanitorSignInWebViewHost> { UnsupportedJanitorSignInWebViewHost }
  viewModel<JanitorSignInViewModel>()
}
