package dev.marzahn.gloriana.ui.bulkimport

import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.tasks.BulkImportOpener
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.koin.plugin.module.dsl.single
import org.koin.plugin.module.dsl.viewModel

private class CoordinatorBulkImportOpener(private val coordinator: BulkImportCoordinator) : BulkImportOpener {
  override fun open(navigator: ShellNavigator) = coordinator.openCurrent(navigator)
}

@OptIn(KoinExperimentalAPI::class)
internal val bulkImportUiModule = module {
  single<BulkImportCoordinator>()
  single<CoordinatorBulkImportOpener>() bind BulkImportOpener::class
  viewModel<BulkImportViewModel>()
  navigation<BulkImportRoute> { route -> BulkImportScreen(route) }
}
