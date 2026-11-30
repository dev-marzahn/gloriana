package dev.marzahn.gloriana.android

import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import dev.marzahn.gloriana.ui.components.ModalPanel
import dev.marzahn.gloriana.ui.components.ModalSidePanel
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain

private const val PANEL = "panel"
private const val TIMEOUT_MILLIS = 5_000L

class EscapeKeyTest {
  private val sheet = SheetInPlaceOfTheApp()
  private val compose = createAndroidComposeRule<MainActivity>()

  @get:Rule
  val rules: RuleChain = RuleChain.outerRule(sheet).around(compose)

  @Test
  fun escapeClosesAnOpenModalSheetBeforeTheScreensBackHandler() {
    compose.runOnIdle { sheet.screenTakesBack = true }
    openTheSheet()
    pressEscape()
    awaitTheSheetClosed()
    compose.runOnIdle { assertEquals(emptyList<Boolean>(), sheet.screenBacks) }
  }

  @Test
  fun escapeWithNothingOpenReachesTheScreensBackHandlerAsEscape() {
    compose.runOnIdle { sheet.screenTakesBack = true }
    compose.waitForIdle()
    pressEscape()
    compose.runOnIdle {
      assertEquals(listOf(true), sheet.screenBacks)
      assertFalse(compose.activity.isFinishing)
    }
  }

  @Test
  fun escapeWithNoBackHandlerKeepsTheAppOpen() {
    pressEscape()
    compose.runOnIdle { assertFalse(compose.activity.isFinishing) }
  }

  private fun openTheSheet() {
    compose.runOnIdle { sheet.open = true }
    compose.waitUntil(TIMEOUT_MILLIS) { panelShows() }
    compose.waitForIdle()
  }

  private fun awaitTheSheetClosed() {
    compose.waitUntil(TIMEOUT_MILLIS) { !sheet.open }
    compose.onNodeWithTag(PANEL).assertIsNotDisplayed()
  }

  private fun pressEscape() = InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_ESCAPE)

  private fun panelShows(): Boolean = compose.onAllNodesWithTag(PANEL).fetchSemanticsNodes().isNotEmpty()
}

private class SheetInPlaceOfTheApp : ExternalResource() {
  var open by mutableStateOf(false)
  var screenTakesBack by mutableStateOf(false)
  val screenBacks = mutableListOf<Boolean>()

  private val replaceTheAppOnceCreated = ActivityLifecycleCallback { activity, stage ->
    if (stage == Stage.CREATED) (activity as MainActivity).showSheet()
  }

  private fun MainActivity.showSheet() = setContent {
    NavigationBackHandler(
      state = rememberNavigationEventState(NavigationEventInfo.None),
      isBackEnabled = screenTakesBack,
      onBackCompleted = { screenBacks += escapeKey.isEscapeBack },
    )
    GlorianaTheme(WidthClass.of(400.dp)) {
      val modal = ModalPanel(open, swipeable = true) { open = it }
      ModalSidePanel(modal, panel = { BasicText(PANEL, Modifier.testTag(PANEL)) }, Modifier.fillMaxSize()) {
        BasicText("Beside the panel")
      }
    }
  }

  override fun before() = ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(replaceTheAppOnceCreated)

  override fun after() =
    ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(replaceTheAppOnceCreated)
}
