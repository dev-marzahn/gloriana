package dev.marzahn.gloriana.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.marzahn.gloriana.android.tasks.NoticeTapExtra
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.tasks.NoticeTaps
import org.koin.android.ext.android.get
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
  private val noticeTaps: NoticeTaps by inject()

  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    val restored = savedInstanceState != null
    NoticeTapExtra.atLaunch(NoticeTapExtra.of(intent), restored, intent.launchedFromHistory)?.let(noticeTaps::tapped)
    askForNotificationsOnFirstTask(get())
    askForLocalNetworkWhenNeeded(get())
    setContent { App() }
    letContentFrameTakeTouchModeFocusBeforePie()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    NoticeTapExtra.decoded(NoticeTapExtra.of(intent))?.let(noticeTaps::tapped)
  }
}

private val Intent.launchedFromHistory: Boolean
  get() = flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
