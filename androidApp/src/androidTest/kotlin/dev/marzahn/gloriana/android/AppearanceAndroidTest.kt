package dev.marzahn.gloriana.android

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.View
import android.view.Window
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.logic.settings.Appearance
import dev.marzahn.gloriana.logic.settings.Appearances
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.koin.core.context.GlobalContext
import java.io.FileInputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val UI_WAIT_MILLIS = 5_000L
private const val POLL_INTERVAL_MILLIS = 50L

@OptIn(ExperimentalTestApi::class)
class AppearanceAndroidTest {
  @Test
  fun darkColdStartInLightSystemAppliesDarkNightBitsWindowAndBars() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val appearances = GlobalContext.get().get<Appearances>()
    runBlocking { appearances.choose(Appearance.Dark) }
    OpeningAppearanceStore.write(context, Appearance.Dark)

    try {
      ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        scenario.onActivity { activity ->
          assertTrue(activity.resources.configuration.isNightMode)
          val background = assertIs<ColorDrawable>(activity.window.decorView.background)
          assertEquals(DarkLookColors.canvas.toArgb(), background.color)
          val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
          assertFalse(controller.isAppearanceLightStatusBars)
          assertFalse(controller.isAppearanceLightNavigationBars)
        }
      }
    } finally {
      runBlocking { appearances.choose(Appearance.Default) }
      OpeningAppearanceStore.write(context, Appearance.Default)
    }
  }

  @Test
  fun aStartWithNoCachedChoiceTakesTheStoredOneAndCachesItForTheNextStart() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val appearances = GlobalContext.get().get<Appearances>()
    runBlocking { appearances.choose(Appearance.Dark) }
    waitForCondition("the app to have cached the choice") {
      OpeningAppearanceStore.read(context) == Appearance.Dark
    }
    context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit(commit = true) { clear() }

    try {
      ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        waitForCondition("the stored dark mode") { scenario.hasAppearance(dark = true, lightBars = false) }
        assertEquals(Appearance.Dark, OpeningAppearanceStore.read(context))
      }
    } finally {
      runBlocking { appearances.choose(Appearance.Default) }
      OpeningAppearanceStore.write(context, Appearance.Default)
    }
  }

  @Test
  fun modalBottomSheetBarsFollowGlorianaThemeDark() = runAndroidComposeUiTest<MainActivity> {
    var dark by mutableStateOf(true)
    var sheetWindow: Window? = null
    var sheetView: View? = null

    runOnUiThread {
      assertNotNull(activity).setContent {
        GlorianaTheme(WidthClass.of(400.dp), dark = dark) {
          GlorianaSheet(onDismiss = {}) {
            val view = LocalView.current
            sheetView = view
            sheetWindow = (view.parent as DialogWindowProvider).window
            BasicText("Sheet")
          }
        }
      }
    }

    waitUntil(timeoutMillis = UI_WAIT_MILLIS) { sheetWindow != null && sheetView != null }
    waitForIdle()

    runOnUiThread {
      val controller = WindowCompat.getInsetsController(assertNotNull(sheetWindow), assertNotNull(sheetView))
      assertFalse(controller.isAppearanceLightStatusBars)
      assertFalse(controller.isAppearanceLightNavigationBars)
    }

    runOnIdle { dark = false }
    waitForIdle()

    runOnUiThread {
      val controller = WindowCompat.getInsetsController(assertNotNull(sheetWindow), assertNotNull(sheetView))
      assertTrue(controller.isAppearanceLightStatusBars)
      assertTrue(controller.isAppearanceLightNavigationBars)
    }
  }

  @Test
  fun systemFlipUnderSystemDefaultUpdatesStatusAndNavigationBarIcons() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context = instrumentation.targetContext
    val appearances = GlobalContext.get().get<Appearances>()
    runBlocking { appearances.choose(Appearance.SystemDefault) }
    OpeningAppearanceStore.write(context, Appearance.SystemDefault)

    val initialNightMode = readSystemNightMode()
    setSystemNightMode("no")
    try {
      ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        waitForCondition("initial light mode") {
          scenario.hasAppearance(dark = false, lightBars = true)
        }

        setSystemNightMode("yes")
        waitForCondition("dark configuration and canvas") {
          scenario.hasConfigurationAndCanvas(dark = true)
        }
        scenario.assertBarIcons(dark = true)

        setSystemNightMode("no")
        waitForCondition("light configuration and canvas") {
          scenario.hasConfigurationAndCanvas(dark = false)
        }
        scenario.assertBarIcons(dark = false)
      }
    } finally {
      setSystemNightMode(initialNightMode)
    }
  }

  @Test
  fun switchingFromFixedLightLaunchToSystemDefaultFollowsSystemFlip() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val appearances = GlobalContext.get().get<Appearances>()
    runBlocking { appearances.choose(Appearance.Light) }
    OpeningAppearanceStore.write(context, Appearance.Light)

    val initialNightMode = readSystemNightMode()
    setSystemNightMode("no")
    try {
      ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        waitForCondition("initial fixed light mode") {
          scenario.hasAppearance(dark = false, lightBars = true)
        }

        runBlocking { appearances.choose(Appearance.SystemDefault) }
        waitForCondition("cached appearance updated to SystemDefault") {
          OpeningAppearanceStore.read(context) == Appearance.SystemDefault
        }

        setSystemNightMode("yes")
        waitForCondition("dark configuration and canvas after switching to SystemDefault") {
          scenario.hasConfigurationAndCanvas(dark = true)
        }
        scenario.assertBarIcons(dark = true)

        setSystemNightMode("no")
        waitForCondition("light configuration and canvas after flipping back") {
          scenario.hasConfigurationAndCanvas(dark = false)
        }
        scenario.assertBarIcons(dark = false)
      }
    } finally {
      runBlocking { appearances.choose(Appearance.Default) }
      OpeningAppearanceStore.write(context, Appearance.Default)
      setSystemNightMode(initialNightMode)
    }
  }

  private fun readSystemNightMode(): String {
    val output = runShellCommand("cmd uimode night")
    return output.substringAfter("Night mode:", "").trim().ifEmpty {
      error("Unexpected output from cmd uimode night: $output")
    }
  }

  private fun setSystemNightMode(mode: String) {
    runShellCommand("cmd uimode night $mode")
  }

  private fun runShellCommand(command: String): String =
    InstrumentationRegistry.getInstrumentation()
      .uiAutomation
      .executeShellCommand(command)
      .use { descriptor -> FileInputStream(descriptor.fileDescriptor).readBytes().decodeToString() }

  private fun waitForCondition(description: String, check: () -> Boolean) {
    val deadline = SystemClock.uptimeMillis() + UI_WAIT_MILLIS
    while (SystemClock.uptimeMillis() < deadline) {
      if (check()) return
      Thread.sleep(POLL_INTERVAL_MILLIS)
    }
    error("Timed out waiting for: $description")
  }

  private fun ActivityScenario<MainActivity>.assertBarIcons(dark: Boolean) {
    val expectLightIcons = !dark
    val expected = if (dark) "light on dark" else "dark on light"
    onActivity { activity ->
      val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
      assertEquals(
        expectLightIcons,
        controller.isAppearanceLightStatusBars,
        "status bar icons should be $expected",
      )
      assertEquals(
        expectLightIcons,
        controller.isAppearanceLightNavigationBars,
        "navigation bar icons should be $expected",
      )
    }
  }

  private fun MainActivity.hasConfigurationAndCanvas(dark: Boolean): Boolean {
    val expectedCanvas = if (dark) DarkLookColors.canvas.toArgb() else LightLookColors.canvas.toArgb()
    val background = window.decorView.background as? ColorDrawable
    return resources.configuration.isNightMode == dark && background?.color == expectedCanvas
  }

  private fun ActivityScenario<MainActivity>.hasConfigurationAndCanvas(dark: Boolean): Boolean {
    var ready = false
    onActivity { activity -> ready = activity.hasConfigurationAndCanvas(dark) }
    return ready
  }

  private fun ActivityScenario<MainActivity>.hasAppearance(dark: Boolean, lightBars: Boolean): Boolean {
    var ready = false
    onActivity { activity ->
      val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
      ready = activity.hasConfigurationAndCanvas(dark) &&
        controller.isAppearanceLightStatusBars == lightBars &&
        controller.isAppearanceLightNavigationBars == lightBars
    }
    return ready
  }
}
