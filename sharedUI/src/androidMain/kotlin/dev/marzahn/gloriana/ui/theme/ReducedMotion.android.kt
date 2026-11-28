package dev.marzahn.gloriana.ui.theme

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

private const val NORMAL_ANIMATOR_SCALE = 1f
private const val ANIMATIONS_REMOVED = 0f

private fun Context.animationsRemoved(): Boolean =
  Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, NORMAL_ANIMATOR_SCALE) ==
    ANIMATIONS_REMOVED

@Composable
actual fun rememberReducedMotion(): Boolean {
  val context = LocalContext.current
  var reduced by remember(context) { mutableStateOf(context.animationsRemoved()) }
  DisposableEffect(context) {
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
      override fun onChange(selfChange: Boolean) {
        reduced = context.animationsRemoved()
      }
    }
    val resolver = context.contentResolver
    val animatorScale = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
    resolver.registerContentObserver(animatorScale, false, observer)
    onDispose { resolver.unregisterContentObserver(observer) }
  }
  return reduced
}
