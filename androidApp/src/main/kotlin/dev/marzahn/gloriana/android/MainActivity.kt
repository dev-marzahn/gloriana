package dev.marzahn.gloriana.android

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.setContent
import dev.marzahn.gloriana.android.tasks.NoticeTapExtra
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.tasks.NoticeTaps
import org.koin.android.ext.android.get
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
  private val noticeTaps: NoticeTaps by inject()
  internal val escapeKey = EscapeKey()
  private val appearance = ActivityAppearance.forDevice()

  override fun attachBaseContext(newBase: Context) {
    val overrideConfig = appearance.attachBaseContext(newBase)
    super.attachBaseContext(newBase)
    overrideConfig?.let(::applyOverrideConfiguration)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    appearance.onCreate(this)
    super.onCreate(savedInstanceState)
    val restored = savedInstanceState != null
    NoticeTapExtra.atLaunch(NoticeTapExtra.of(intent), restored, intent.launchedFromHistory)?.let(noticeTaps::tapped)
    askForNotificationsOnFirstTask(get())
    askForLocalNetworkWhenNeeded(get())
    val initialAppearance = appearance.choice
    setContent {
      App(
        escapeKey = escapeKey,
        initialAppearance = initialAppearance,
        systemDark = appearance.systemDark,
        onAppearanceChange = { choice, dark -> appearance.apply(this, choice, dark) },
      )
    }
    letContentFrameTakeTouchModeFocusBeforePie()
  }

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    appearance.onConfigurationChanged(this, newConfig)
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    NoticeTapExtra.decoded(NoticeTapExtra.of(intent))?.let(noticeTaps::tapped)
  }

  override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
    if (!event.isPlainEscape) return super.onKeyDown(keyCode, event)
    event.startTracking()
    return true
  }

  override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
    if (!event.isPlainEscape) return super.onKeyUp(keyCode, event)
    if (event.completesAPress) escapeKey.goBack(onBackPressedDispatcher::backWithinTheApp)
    return true
  }
}

private val Intent.launchedFromHistory: Boolean
  get() = flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0

private val KeyEvent.isPlainEscape: Boolean
  get() = keyCode == KeyEvent.KEYCODE_ESCAPE && hasNoModifiers()

private val KeyEvent.completesAPress: Boolean
  get() = isTracking && !isCanceled

private fun OnBackPressedDispatcher.backWithinTheApp() {
  if (hasEnabledCallbacks()) onBackPressed()
}
