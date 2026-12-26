package dev.marzahn.gloriana.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.settings.Appearance
import dev.marzahn.gloriana.logic.settings.Appearances
import dev.marzahn.gloriana.logic.settings.StartTabs
import dev.marzahn.gloriana.ui.components.WindowFocusHost
import dev.marzahn.gloriana.ui.connections.KeysGateBeforeShell
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.LocalSafeArea
import dev.marzahn.gloriana.ui.navigation.QuitQuestion
import dev.marzahn.gloriana.ui.navigation.QuitRequests
import dev.marzahn.gloriana.ui.navigation.RecordShownTabs
import dev.marzahn.gloriana.ui.navigation.Shell
import dev.marzahn.gloriana.ui.navigation.ShellInsets
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.platformHasSystemBack
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.regexscripts.RegexJsonReadsStopOnceTheirPagesClose
import dev.marzahn.gloriana.ui.setup.FirstSetup
import dev.marzahn.gloriana.ui.setup.SetupGate
import dev.marzahn.gloriana.ui.tasks.NoticeTaps
import dev.marzahn.gloriana.ui.tasks.OpenNoticeTaps
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI

@Composable
fun App(
  modifier: Modifier = Modifier,
  escapeKey: EscapeKey = remember { EscapeKey() },
  initialAppearance: Appearance = Appearance.Default,
  systemDark: Boolean = isSystemInDarkTheme(),
  onAppearanceChange: (Appearance, Boolean) -> Unit = { _, _ -> },
) {
  val startTabs: StartTabs = koinInject()
  val appearances: Appearances = koinInject()
  var start by rememberSaveable { mutableStateOf<Destination?>(null) }
  val appearance by remember(appearances) {
    appearances.choice.fallingBackTo(Appearance.Default)
  }.collectAsStateWithLifecycle(initialValue = initialAppearance)
  LaunchedEffect(startTabs) {
    if (start == null) start = Destination.of(startTabs.opening())
  }
  val dark = appearance.isDark(systemDark)
  SideEffect { onAppearanceChange(appearance, dark) }
  when (val opening = start) {
    null -> CanvasWhileOpening(dark, modifier)
    else -> OpenedApp(opening, startTabs, dark, escapeKey, modifier)
  }
}

@Composable
private fun CanvasWhileOpening(dark: Boolean, modifier: Modifier = Modifier) {
  ThemedForItsWidth(dark, modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().background(GlorianaTheme.colors.canvas))
  }
}

@Composable
private fun ThemedForItsWidth(dark: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  WindowFocusHost { host ->
    BoxWithConstraints(modifier.then(host)) {
      GlorianaTheme(WidthClass.of(maxWidth), dark = dark, content = content)
    }
  }
}

@OptIn(KoinExperimentalAPI::class)
@Composable
private fun OpenedApp(
  start: Destination,
  startTabs: StartTabs,
  dark: Boolean,
  escapeKey: EscapeKey,
  modifier: Modifier = Modifier,
) {
  val navigator = rememberShellNavigator(start)
  val noticeTaps: NoticeTaps = koinInject()
  val firstSetup: FirstSetup = koinInject()
  val setupGate by firstSetup.gate.collectAsStateWithLifecycle()
  OnceSetupEnded(setupGate) { RecordShownTabs(navigator, startTabs::recordShown) }
  GlorianaApp(
    koinEntryProvider(),
    navigator,
    escapeKey,
    modifier,
    dark = dark,
    messages = koinInject(),
    quitRequests = koinInject(),
    setupGate = setupGate,
    beforeShell = { shell ->
      KeysGateBeforeShell(
        shell = {
          shell()
          OnceSetupEnded(setupGate) { OpenNoticeTaps(noticeTaps, navigator) }
          RowWorkClosesWhenListsHide(navigator)
          RegexJsonReadsStopOnceTheirPagesClose(navigator)
        },
      )
    },
  )
}

@Composable
internal fun OnceSetupEnded(setupGate: SetupGate, content: @Composable () -> Unit) {
  if (setupGate == SetupGate.Ended) content()
}

@Composable
internal fun GlorianaApp(
  entryProvider: (NavKey) -> NavEntry<NavKey>,
  navigator: ShellNavigator,
  escapeKey: EscapeKey,
  modifier: Modifier = Modifier,
  dark: Boolean = isSystemInDarkTheme(),
  hasSystemBack: Boolean = platformHasSystemBack,
  messages: AppMessages = remember { AppMessages() },
  quitRequests: QuitRequests = remember { QuitRequests() },
  setupGate: SetupGate = SetupGate.Ended,
  beforeShell: @Composable (shell: @Composable () -> Unit) -> Unit = { shell -> shell() },
  safeArea: WindowInsets = ShellInsets.systemSafeArea,
) {
  val decorators = listOf(
    rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
    rememberViewModelStoreNavEntryDecorator(),
  )
  val entries = Destination.entries.associateWith { destination ->
    rememberDecoratedNavEntries(navigator.stack(destination), decorators, entryProvider)
  }
  CompositionLocalProvider(LocalSafeArea provides safeArea) {
    ThemedForItsWidth(dark, modifier) {
      QuitQuestion(navigator, quitRequests)
      beforeShell { Shell(navigator, entries, hasSystemBack, escapeKey, messages, setupGate) }
    }
  }
}
