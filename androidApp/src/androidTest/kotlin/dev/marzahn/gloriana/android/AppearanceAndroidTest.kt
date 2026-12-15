package dev.marzahn.gloriana.android

import android.graphics.drawable.ColorDrawable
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
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.marzahn.gloriana.logic.settings.Appearance
import dev.marzahn.gloriana.logic.settings.Appearances
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.koin.core.context.GlobalContext
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val SHEET_WAIT_MILLIS = 5_000L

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

    waitUntil(timeoutMillis = SHEET_WAIT_MILLIS) { sheetWindow != null && sheetView != null }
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
}
