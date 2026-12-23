package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.startedChatWithASnippet
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.ConnectionScreen
import dev.marzahn.gloriana.ui.connections.ConnectionViewModel
import dev.marzahn.gloriana.ui.connections.FormField
import dev.marzahn.gloriana.ui.connections.ModelSettingsRoute
import dev.marzahn.gloriana.ui.connections.ModelSettingsScreen
import dev.marzahn.gloriana.ui.connections.ModelSettingsViewModel
import dev.marzahn.gloriana.ui.connections.PageIntent
import dev.marzahn.gloriana.ui.presets.PresetIntent
import dev.marzahn.gloriana.ui.presets.PresetRoute
import dev.marzahn.gloriana.ui.presets.PresetScreen
import dev.marzahn.gloriana.ui.presets.PresetViewModel
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.edit
import dev.marzahn.gloriana.ui.settings.summary.SummaryField
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsRoute
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsScreen
import dev.marzahn.gloriana.ui.settings.summary.SummarySettingsViewModel
import dev.marzahn.gloriana.ui.settings.writing.WritingSettingsRoute
import dev.marzahn.gloriana.ui.settings.writing.WritingSettingsScreen
import dev.marzahn.gloriana.ui.settings.writing.WritingSettingsViewModel
import dev.marzahn.gloriana.ui.summary.SummaryIntent
import dev.marzahn.gloriana.ui.summary.SummaryRoute
import dev.marzahn.gloriana.ui.summary.SummaryScreen
import dev.marzahn.gloriana.ui.summary.SummaryViewModel
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.StubModelServer
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.koin.compose.viewmodel.koinViewModel
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

private class OpenPage<V>(val navigator: ShellNavigator, val route: NavKey, val viewModel: V)

@HeavyUi
@OptIn(ExperimentalTestApi::class)
class LeaveGuardAfterAnEditTest {
  private fun <V : Any> ComposeUiTest.openPage(
    library: LiveLibrary,
    route: NavKey,
    destination: Destination,
    viewModel: @Composable () -> V,
    screen: @Composable () -> Unit,
  ): OpenPage<V> {
    lateinit var page: OpenPage<V>
    setContent {
      library.Show {
        val navigator = rememberShellNavigator(destination)
        remember(navigator) { navigator.push(route, destination) }
        page = OpenPage(navigator, route, viewModel())
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          Box(Modifier.size(400.dp, 900.dp)) {
            GlorianaTheme(WidthClass.of(400.dp)) { WithoutSystemBars(screen) }
          }
        }
      }
    }
    waitForIdle()
    return page
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) =
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

  private fun <V> ComposeUiTest.assertAsksWhenLeftRightAfter(page: OpenPage<V>, edit: V.() -> Unit) {
    waitFor(hasSetTextAction())
    val navigator = page.navigator
    runOnIdle {
      assertNull(navigator.pendingLeave)
      page.viewModel.edit()
      navigator.pop(navigator.current)
      assertNotNull(navigator.pendingLeave)
      assertTrue(page.route in navigator.stack(navigator.current))
    }
  }

  @Test
  fun aConnectionAsks() = runComposeUiTest {
    LiveLibrary.use { library ->
      val route = ConnectionRoute.Saved(library.created("Work").id)
      val page = openPage(library, route, Destination.Settings, { koinViewModel<ConnectionViewModel>() }) {
        ConnectionScreen(route)
      }
      assertAsksWhenLeftRightAfter(page) { on(PageIntent.Edit(FormField.Name) { it.copy(name = "Works") }) }
    }
  }

  @Test
  fun aPresetAsks() = runComposeUiTest {
    LiveLibrary.use { library ->
      val route = PresetRoute(library.createdPreset("Vivid").id)
      val page = openPage(library, route, Destination.Library, { koinViewModel<PresetViewModel>() }) {
        PresetScreen(route)
      }
      assertAsksWhenLeftRightAfter(page) { on(PresetIntent.SetName("Vivider")) }
    }
  }

  @Test
  fun modelSettingsAsk() = runComposeUiTest {
    LiveLibrary.use { library ->
      val viewModel = @Composable { koinViewModel<ModelSettingsViewModel>() }
      val page = openPage(library, ModelSettingsRoute, Destination.Settings, viewModel) { ModelSettingsScreen() }
      assertAsksWhenLeftRightAfter(page) { edit(Sampler.TopK, "4") }
    }
  }

  @Test
  fun writingSettingsAsk() = runComposeUiTest {
    LiveLibrary.use { library ->
      val viewModel = @Composable { koinViewModel<WritingSettingsViewModel>() }
      val page = openPage(library, WritingSettingsRoute, Destination.Settings, viewModel) { WritingSettingsScreen() }
      assertAsksWhenLeftRightAfter(page) { editPrompt("T") }
    }
  }

  @Test
  fun summarySettingsAsk() = runComposeUiTest {
    LiveLibrary.use { library ->
      val route = SummarySettingsRoute()
      val viewModel = @Composable { koinViewModel<SummarySettingsViewModel>() }
      val page = openPage(library, route, Destination.Settings, viewModel) { SummarySettingsScreen(route) }
      assertAsksWhenLeftRightAfter(page) { editText(SummaryField.Text.Prompt, "S") }
    }
  }

  @Test
  fun aSnippetEditOnTheSummaryPageAsks() = LiveLibrary.use { library ->
    StubModelServer.start().use { server ->
      val route = SummaryRoute(runBlocking { library.startedChatWithASnippet(server) })
      runComposeUiTest {
        val viewModel = @Composable { koinViewModel<SummaryViewModel>() }
        val page = openPage(library, route, Destination.Chats, viewModel) { SummaryScreen(route) }
        val edit = hasText(text(Res.string.edit)) and hasClickAction()
        waitFor(edit)
        onNode(edit).performScrollTo().performClick()
        assertAsksWhenLeftRightAfter(page) { on(SummaryIntent.TypeEdit("Rewritten")) }
      }
    }
  }
}
