package dev.marzahn.gloriana.ui.components

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.ExternalResource

internal const val DEVICE_TIMEOUT_MILLIS = 5_000L

internal class ShowSoftKeyboard : ExternalResource() {
  private var previous: String? = null

  override fun before() {
    InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    previous = runShell("settings get secure show_ime_with_hard_keyboard").trim()
    runShell("settings put secure show_ime_with_hard_keyboard 1")
  }

  override fun after() {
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
