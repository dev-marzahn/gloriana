package dev.marzahn.gloriana.android

import android.view.KeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

class ClosedSidePanelTest {
  private val sheet = SheetInPlaceOfTheApp()
  private val compose = createAndroidComposeRule<MainActivity>()

  @get:Rule
  val rules: RuleChain = RuleChain.outerRule(sheet).around(compose)

  @Test
  fun backTakesTheClosedPanelOutOfTheSemanticsTreeAndFocus() = closesBy { press(KeyEvent.KEYCODE_BACK) }

  @Test
  fun escapeTakesTheClosedPanelOutOfTheSemanticsTreeAndFocus() = closesBy { press(KeyEvent.KEYCODE_ESCAPE) }

  @Test
  fun theToggleTakesTheClosedPanelOutOfTheSemanticsTreeAndFocus() = closesBy {
    compose.runOnIdle { sheet.open = false }
  }

  private fun closesBy(close: () -> Unit) {
    compose.openThe(sheet)
    compose.onNodeWithTag(PANEL).assertIsFocused()

    close()

    compose.waitUntil(TIMEOUT_MILLIS) { !compose.panelShows() }
    compose.onAllNodes(isFocused()).assertCountEquals(0)
  }

  private fun press(keyCode: Int) = InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(keyCode)
}
