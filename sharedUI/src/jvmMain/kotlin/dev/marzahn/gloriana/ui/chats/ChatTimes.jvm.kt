package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
actual fun rememberLocalTimeFormats(): LocalTimeFormats = remember {
  JavaTimeFormats(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT), Locale.getDefault())
}
