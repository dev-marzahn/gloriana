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
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import androidx.test.uiautomator.waitForStable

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

  fun waitFor(expected: BySelector): UiObject2 =
    checkNotNull(device.wait(Until.findObject(expected.inApp()), STEP_TIMEOUT_MILLIS)) {
      "$expected didn't show within $STEP_TIMEOUT_MILLIS ms"
    }

  fun waitUntilGone(left: BySelector) {
    check(device.wait(Until.gone(left.inApp()), STEP_TIMEOUT_MILLIS)) {
      "$left still showed after $STEP_TIMEOUT_MILLIS ms"
    }
  }

  fun scrollUpUntilDrawn(
    expected: BySelector,
    messageAbove: BySelector,
    drawn: (screen: Bitmap, place: Rect) -> Boolean,
  ) {
    val list = waitUntilStill(By.scrollable(true))
    val drawnInFull = device.wait({ screen ->
      val topInView = screen.hasObject(messageAbove.inApp())
      if (!topInView) list.scroll(Direction.UP, SMALL_SCROLL)
      val place = screen.findObject(expected.inApp())?.visibleBounds
      val picture = instrumentation.uiAutomation.takeScreenshot()
      topInView && place != null && picture != null && drawn(picture, place)
    }, STEP_TIMEOUT_MILLIS)
    check(drawnInFull) { "$expected wasn't drawn in full within $STEP_TIMEOUT_MILLIS ms" }
  }

  fun tap(target: BySelector) = waitUntilStill(target).click()

  fun scrollUpTo(expected: BySelector): UiObject2 {
    waitUntilStill(By.scrollable(true)).scrollUntil(Direction.UP, Until.findObject(expected.inApp()))
    return waitFor(expected)
  }

  private fun waitUntilStill(moving: BySelector): UiObject2 {
    val shown = waitFor(moving)
    val stable = shown.waitForStable(STEP_TIMEOUT_MILLIS, requireStableScreenshot = false)
    check(!stable.isTimeout) { "$moving still moved after $STEP_TIMEOUT_MILLIS ms" }
    return shown
  }

  fun back() {
    device.pressBack()
  }

  private fun BySelector.inApp(): BySelector = By.copy(this).pkg(APP)
}
