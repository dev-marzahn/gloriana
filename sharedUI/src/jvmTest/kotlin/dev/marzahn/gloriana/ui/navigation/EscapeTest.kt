package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.logic.testing.DESKTOP_WINDOW_TAG
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.components.ModalPanel
import dev.marzahn.gloriana.ui.components.ModalSidePanel
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.testing.withDesktopWindow
import org.junit.jupiter.api.Tag
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals

private const val PANEL_BESIDE = "Beside the panel"
private val CompactWindow = DpSize(400.dp, 700.dp)

@HeavyUi
@Tag(DESKTOP_WINDOW_TAG)
class EscapeTest {
  private data object Pushed : NavKey

  private class PushedScreen {
    @Volatile
    var shown = false

    val content: @Composable () -> Unit = {
      DisposableEffect(Unit) {
        shown = true
        onDispose { shown = false }
      }
      Text(Pushed.toString())
    }
  }

  @Test
  fun escapeInADesktopWindowPopsAPushedScreen() {
    val pushed = PushedScreen()
    var shown: ShellNavigator? = null
    val app: @Composable () -> Unit = {
      val navigator = rememberShellNavigator(Destination.Library).also { shown = it }
      GlorianaApp(
        entryProvider = { key -> NavEntry(key) { if (key == Pushed) pushed.content() else Text(key.toString()) } },
        navigator = navigator,
        escapeKey = EscapeKey(),
      )
    }
    withDesktopWindow(CompactWindow, app) {
      awaitUntil("the Shell shows") { shown != null }
      val navigator = checkNotNull(shown)
      onUiThread { navigator.push(Pushed) }
      awaitUntil("the pushed screen shows") { pushed.shown }
      pressKey(KeyEvent.VK_ESCAPE)
      awaitUntil("the pushed screen is gone") { !pushed.shown }
      onUiThread { assertEquals(listOf(Destination.Library.root), navigator.stack(Destination.Library)) }
    }
  }

  @Test
  fun escapeInADesktopWindowClosesTheModalSidePanel() {
    var open by mutableStateOf(true)
    val panel = PushedScreen()
    val app: @Composable () -> Unit = {
      GlorianaTheme(WidthClass.of(CompactWindow.width)) {
        val modal = ModalPanel(open, swipeable = true) { open = it }
        ModalSidePanel(modal, panel = { panel.content() }, Modifier.fillMaxSize()) { Text(PANEL_BESIDE) }
      }
    }
    withDesktopWindow(CompactWindow, app) {
      awaitUntil("the side panel shows") { panel.shown }
      pressKey(KeyEvent.VK_ESCAPE)
      awaitUntil("the side panel is gone") { !panel.shown }
    }
  }
}
