package dev.marzahn.gloriana.android

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

class EscapeKeyTest {
  private val sheet = SheetInPlaceOfTheApp()
  private val compose = createAndroidComposeRule<MainActivity>()

  @get:Rule
  val rules: RuleChain = RuleChain.outerRule(sheet).around(compose)

  @Test
  fun escapeClosesAnOpenModalSheetBeforeTheScreensBackHandler() {
    compose.runOnIdle { sheet.screenTakesBack = true }
    compose.openThe(sheet)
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

  private fun awaitTheSheetClosed() {
    compose.waitUntil(TIMEOUT_MILLIS) { !sheet.open }
    compose.onNodeWithTag(PANEL).assertIsNotDisplayed()
  }

  private fun pressEscape() = InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_ESCAPE)
}
