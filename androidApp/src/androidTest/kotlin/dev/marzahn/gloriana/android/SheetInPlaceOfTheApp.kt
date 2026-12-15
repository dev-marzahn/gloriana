package dev.marzahn.gloriana.android

import androidx.activity.compose.setContent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import dev.marzahn.gloriana.ui.components.ModalPanel
import dev.marzahn.gloriana.ui.components.ModalSidePanel
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.junit.rules.ExternalResource
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

internal const val PANEL = "panel"
internal const val TIMEOUT_MILLIS = 5_000L
private const val MODAL_SHEET_SHARE = 0.88f
private val SHEET_FRACTION_ROUNDED_DOWN = 0.1f..0.4f
private val PANE_SEARCH_FROM = 300.dp

internal fun ComposeTestRule.openThe(sheet: SheetInPlaceOfTheApp) {
  runOnIdle { sheet.open = true }
  waitUntil(TIMEOUT_MILLIS) { panelShows() }
  waitForIdle()
}

internal fun ComposeTestRule.panelShows(): Boolean = onAllNodesWithTag(PANEL).fetchSemanticsNodes().isNotEmpty()

internal class ReplaceAppContent(
  private val content: @Composable MainActivity.() -> Unit,
) : ExternalResource() {
  private val replaceOnceCreated = ActivityLifecycleCallback { activity, stage ->
    if (stage == Stage.CREATED) {
      val main = activity as MainActivity
      main.setContent { main.content() }
    }
  }

  override fun before() = ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(replaceOnceCreated)

  override fun after() = ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(replaceOnceCreated)
}

internal class SheetInPlaceOfTheApp : TestRule {
  var open by mutableStateOf(false)
  var screenTakesBack by mutableStateOf(false)
  val screenBacks = mutableListOf<Boolean>()

  private val replaceContent = ReplaceAppContent {
    NavigationBackHandler(
      state = rememberNavigationEventState(NavigationEventInfo.None),
      isBackEnabled = screenTakesBack,
      onBackCompleted = { screenBacks += escapeKey.isEscapeBack },
    )
    GlorianaTheme(WidthClass.of(400.dp)) {
      val modal = ModalPanel(open, swipeable = true) { open = it }
      val paneWidth = with(LocalDensity.current) { paneWidthPxWithFractionalSheet(PANE_SEARCH_FROM.roundToPx()).toDp() }
      ModalSidePanel(
        modal,
        panel = { BasicText(PANEL, Modifier.testTag(PANEL).focusable()) },
        Modifier.width(paneWidth).fillMaxHeight(),
      ) {
        BasicText("Beside the panel")
      }
    }
  }

  override fun apply(base: Statement, description: Description): Statement = replaceContent.apply(base, description)

  private fun paneWidthPxWithFractionalSheet(fromPx: Int): Int =
    generateSequence(fromPx) { it + 1 }.first { (it * MODAL_SHEET_SHARE) % 1f in SHEET_FRACTION_ROUNDED_DOWN }
}
