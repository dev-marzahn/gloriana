package dev.marzahn.gloriana.walk

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice

private const val APP = "dev.marzahn.gloriana"
private const val FILLED_LIBRARY = "dev.marzahn.gloriana.android.smoke.FilledLibraryActivity"
private const val STEP_TIMEOUT_MILLIS = 20_000L
private const val SMALL_SCROLL = 0.2f

internal fun step(name: String, actions: AppOnScreen.() -> Unit) {
  runCatching { AppOnScreen().actions() }
    .onFailure { throw AssertionError("$name: ${it.message ?: it}", it) }
}

internal class AppOnScreen {
  private val instrumentation = InstrumentationRegistry.getInstrumentation()
  private val device = UiDevice.getInstance(instrumentation)

  fun startEmpty() {
    val launch = instrumentation.context.packageManager.getLaunchIntentForPackage(APP)
    startOnClearedData(checkNotNull(launch) { "$APP isn't installed" })
  }

  fun startFilled() = startOnClearedData(Intent().setClassName(APP, FILLED_LIBRARY))

  private fun startOnClearedData(start: Intent) {
    val cleared = device.executeShellCommand("pm clear $APP").trim()
    check(cleared == "Success") { "The data of $APP wasn't cleared: $cleared" }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      instrumentation.uiAutomation.grantRuntimePermission(APP, Manifest.permission.POST_NOTIFICATIONS)
    }
    instrumentation.context.startActivity(start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }

  fun waitFor(expected: BySelector) = lookUntil("$expected didn't show") { device.hasObject(expected.inApp()) }

  fun waitUntilGone(left: BySelector) = lookUntil("$left still showed") { !device.hasObject(left.inApp()) }

  fun tap(target: BySelector) {
    val place = Stillness<Rect>()
    lookUntil("$target didn't show and hold still") {
      val shown = device.findObject(target.inApp())
      val still = place.holdsAt(shown?.visibleBounds)
      if (still) shown?.click()
      still
    }
  }

  fun type(text: String, into: BySelector) = lookUntil("$into didn't show \"$text\"") {
    val field = device.findObject(into.inApp())
    val typed = field?.text == text
    if (!typed) field?.text = text
    typed
  }

  fun scrollUpTo(expected: BySelector) = scrollUpUntil("$expected didn't show", inView = expected) { true }

  fun scrollUpUntilDrawn(
    expected: BySelector,
    messageAbove: BySelector,
    drawn: (screen: Bitmap, place: Rect) -> Boolean,
  ) = scrollUpUntil("$expected wasn't drawn in full", inView = messageAbove) {
    val place = device.findObject(expected.inApp())?.visibleBounds
    val picture = instrumentation.uiAutomation.takeScreenshot()
    place != null && picture != null && picture.covers(place) && drawn(picture, place)
  }

  private fun scrollUpUntil(unmet: String, inView: BySelector, met: () -> Boolean) {
    val messages = Stillness<List<Rect>>()
    lookUntil(unmet) {
      val reached = device.hasObject(inView.inApp())
      if (!reached) scrollUpOnceStill(messages)
      reached && met()
    }
  }

  private fun scrollUpOnceStill(messages: Stillness<List<Rect>>) {
    val scrollables = device.findObjects(By.scrollable(true).inApp())
    val list = scrollables.maxByOrNull { it.visibleBounds.height() }
    val still = messages.holdsAt(list?.children?.map { it.visibleBounds })
    if (still) list?.scroll(Direction.UP, SMALL_SCROLL)
  }

  fun back() {
    device.pressBack()
  }

  private fun lookUntil(unmet: String, met: () -> Boolean) {
    val metInTime = device.wait({ metUnlessReplaced(met) }, STEP_TIMEOUT_MILLIS)
    check(metInTime) { "$unmet within $STEP_TIMEOUT_MILLIS ms" }
  }

  private fun metUnlessReplaced(met: () -> Boolean): Boolean =
    try {
      met()
    } catch (_: StaleObjectException) {
      false
    }

  private fun BySelector.inApp(): BySelector = By.copy(this).pkg(APP)
}

private fun Bitmap.covers(place: Rect): Boolean = Rect(0, 0, width, height).contains(place)
