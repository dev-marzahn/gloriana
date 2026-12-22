package dev.marzahn.gloriana.ui.components

import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain

internal const val DEVICE_TIMEOUT_MILLIS = 5_000L

internal fun edgeToEdgeKeyboardRules(
  compose: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
): RuleChain = RuleChain
  .outerRule(ShowSoftKeyboard())
  .around(compose)
  .around(
    object : ExternalResource() {
      override fun before() {
        compose.runOnUiThread {
          WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
        }
      }
    },
  )

internal fun AndroidComposeTestRule<*, ComponentActivity>.enterNonTouchMode() {
  val instrumentation = InstrumentationRegistry.getInstrumentation()
  val inTouchMode = { runOnUiThread { activity.window.decorView.isInTouchMode } }
  instrumentation.setInTouchMode(false)
  waitForIdle()
  if (inTouchMode()) {
    instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT)
    waitForIdle()
  }
  assertFalse("Must be in non-touch mode", inTouchMode())
}

internal class ShowSoftKeyboard : ExternalResource() {
  private var previous: String? = null

  override fun before() {
    InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    previous = runShell("settings get secure show_ime_with_hard_keyboard").trim()
    runShell("settings put secure show_ime_with_hard_keyboard 1")
  }

  override fun after() {
    InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    val prior = previous
    if (prior.isNullOrEmpty() || prior == "null") {
      runShell("settings delete secure show_ime_with_hard_keyboard")
    } else {
      runShell("settings put secure show_ime_with_hard_keyboard $prior")
    }
  }

  private fun runShell(command: String): String {
    val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
    return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
  }
}
