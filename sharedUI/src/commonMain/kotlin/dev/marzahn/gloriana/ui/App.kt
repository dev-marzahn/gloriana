package dev.marzahn.gloriana.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import dev.marzahn.gloriana.ui.connections.KeysGateBeforeShell
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.QuitQuestion
import dev.marzahn.gloriana.ui.navigation.QuitRequests
import dev.marzahn.gloriana.ui.navigation.Shell
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.platformHasSystemBack
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.settings.RowWorkClosesOnLeavingSettings
import dev.marzahn.gloriana.ui.setup.FirstSetup
import dev.marzahn.gloriana.ui.setup.SetupGate
import dev.marzahn.gloriana.ui.tasks.NoticeTaps
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI

@OptIn(KoinExperimentalAPI::class)
@Composable
fun App(modifier: Modifier = Modifier) {
  val navigator = rememberShellNavigator()
  val noticeTaps: NoticeTaps = koinInject()
  val firstSetup: FirstSetup = koinInject()
  val setupGate by firstSetup.gate.collectAsStateWithLifecycle()
  GlorianaApp(
    koinEntryProvider(),
    modifier,
    navigator = navigator,
    messages = koinInject(),
    quitRequests = koinInject(),
    setupGate = setupGate,
    beforeShell = { shell ->
      KeysGateBeforeShell(
        shell = {
          shell()
          LaunchedEffect(noticeTaps, navigator) { noticeTaps.openWhileShown(navigator) }
          RowWorkClosesOnLeavingSettings(navigator)
        },
      )
    },
  )
}

@Composable
internal fun GlorianaApp(
  entryProvider: (NavKey) -> NavEntry<NavKey>,
  modifier: Modifier = Modifier,
  navigator: ShellNavigator = rememberShellNavigator(),
  hasSystemBack: Boolean = platformHasSystemBack,
  messages: AppMessages = remember { AppMessages() },
  quitRequests: QuitRequests = remember { QuitRequests() },
  setupGate: SetupGate = SetupGate.Ended,
  beforeShell: @Composable (shell: @Composable () -> Unit) -> Unit = { shell -> shell() },
) {
  val decorators = listOf(
    rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
    rememberViewModelStoreNavEntryDecorator(),
  )
  val entries = Destination.entries.associateWith { destination ->
    rememberDecoratedNavEntries(navigator.stack(destination), decorators, entryProvider)
  }
  BoxWithConstraints(modifier) {
    GlorianaTheme(WidthClass.of(maxWidth)) {
      QuitQuestion(navigator, quitRequests)
      beforeShell { Shell(navigator, entries, hasSystemBack, messages, setupGate) }
    }
  }
}
