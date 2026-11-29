package dev.marzahn.gloriana.ui.chats

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.time.format.DateTimeFormatter

@Composable
actual fun rememberLocalTimeFormats(): LocalTimeFormats {
  val configuration = LocalConfiguration.current
  val twentyFourHours = rememberTwentyFourHourSetting(LocalContext.current)
  return remember(configuration, twentyFourHours) {
    val locale = configuration.locales[0]
    val skeleton = if (twentyFourHours) "Hm" else "hm"
    JavaTimeFormats(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton)), locale)
  }
}

@Composable
private fun rememberTwentyFourHourSetting(context: Context): Boolean {
  var twentyFourHours by remember(context) { mutableStateOf(DateFormat.is24HourFormat(context)) }
  DisposableEffect(context) {
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
      override fun onChange(selfChange: Boolean) {
        twentyFourHours = DateFormat.is24HourFormat(context)
      }
    }
    val resolver = context.contentResolver
    resolver.registerContentObserver(Settings.System.getUriFor(Settings.System.TIME_12_24), false, observer)
    onDispose { resolver.unregisterContentObserver(observer) }
  }
  return twentyFourHours
}
