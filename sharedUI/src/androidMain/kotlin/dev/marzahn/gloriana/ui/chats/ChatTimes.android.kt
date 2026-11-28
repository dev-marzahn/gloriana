package dev.marzahn.gloriana.ui.chats

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.time.format.DateTimeFormatter

@Composable
actual fun rememberLocalTimeFormats(): LocalTimeFormats {
  val context = LocalContext.current
  val configuration = LocalConfiguration.current
  return remember(configuration) {
    val locale = configuration.locales[0]
    val skeleton = if (DateFormat.is24HourFormat(context)) "Hm" else "hm"
    JavaTimeFormats(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton)), locale)
  }
}
