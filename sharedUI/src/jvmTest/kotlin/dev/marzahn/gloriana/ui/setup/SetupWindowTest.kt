package dev.marzahn.gloriana.ui.setup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.marzahn.gloriana.logic.testing.DESKTOP_WINDOW_TAG
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.pushedPages
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to
import dev.marzahn.gloriana.ui.resources.back_to_setup
import dev.marzahn.gloriana.ui.resources.setup_back
import dev.marzahn.gloriana.ui.resources.setup_begin
import dev.marzahn.gloriana.ui.resources.setup_skip_setup
import dev.marzahn.gloriana.ui.testing.DesktopWindow
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.withDesktopWindow
import org.junit.jupiter.api.Tag
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals

private val WorkbenchWindow = DpSize(1024.dp, 768.dp)
private const val A_TEMPLATE = "OpenRouter"

@OptIn(KoinExperimentalAPI::class)
@HeavyUi
@Tag(DESKTOP_WINDOW_TAG)
class SetupWindowTest {
  private class Opened(val library: LiveLibrary, val navigator: ShellNavigator)

  private fun backToSetup() = text(Res.string.back_to, text(Res.string.back_to_setup))

  private fun onTheSetupsConnectionPage(test: DesktopWindow.(Opened) -> Unit) =
    LiveLibrary.use(firstSetupShown = true) { library ->
      var shown: ShellNavigator? = null
      val app: @Composable () -> Unit = {
        library.Show {
          val navigator = rememberShellNavigator(Destination.Library).also { shown = it }
          val gate by koinInject<FirstSetup>().gate.collectAsStateWithLifecycle()
          GlorianaApp(koinEntryProvider(), escapeKey = EscapeKey(), navigator = navigator, setupGate = gate)
        }
      }
      withDesktopWindow(WorkbenchWindow, app) {
        click(text(Res.string.setup_begin))
        click(A_TEMPLATE)
        awaitUntil("the Connection page replaces the step") {
          shows(backToSetup()) && !shows(text(Res.string.setup_back))
        }
        test(Opened(library, checkNotNull(shown)))
      }
    }

  @Test
  fun onTheWorkbenchTheSetupsConnectionPageLeadsBackToTheStep() = onTheSetupsConnectionPage { opened ->
    click(backToSetup())

    awaitUntil("the Connection page closes") { opened.navigator.pushedPages(Destination.Settings).isEmpty() }
    awaitUntil("the Connection step shows again") { shows(text(Res.string.setup_back)) }
  }

  @Test
  fun onTheWorkbenchTheSetupsConnectionPageCanSkipTheSetup() = onTheSetupsConnectionPage { opened ->
    click(text(Res.string.setup_skip_setup))

    awaitUntil("the setup ends") { opened.library.koin.get<FirstSetup>().gate.value == SetupGate.Ended }
    onUiThread { assertEquals(Destination.Chats, opened.navigator.current) }
  }
}
