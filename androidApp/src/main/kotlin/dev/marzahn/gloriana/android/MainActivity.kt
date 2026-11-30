package dev.marzahn.gloriana.android

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.marzahn.gloriana.android.tasks.NoticeTapExtra
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.tasks.NoticeTaps
import org.koin.android.ext.android.get
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
  private val noticeTaps: NoticeTaps by inject()
  internal val escapeKey = EscapeKey()

  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    val restored = savedInstanceState != null
    NoticeTapExtra.atLaunch(NoticeTapExtra.of(intent), restored, intent.launchedFromHistory)?.let(noticeTaps::tapped)
    askForNotificationsOnFirstTask(get())
    askForLocalNetworkWhenNeeded(get())
    setContent { App(escapeKey = escapeKey) }
    letContentFrameTakeTouchModeFocusBeforePie()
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
