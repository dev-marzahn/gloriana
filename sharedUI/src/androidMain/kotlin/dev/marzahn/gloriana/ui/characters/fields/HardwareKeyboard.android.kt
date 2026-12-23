package dev.marzahn.gloriana.ui.characters.fields

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration

@Composable
@ReadOnlyComposable
internal actual fun isHardwareKeyboardThere(): Boolean {
  val configuration = LocalConfiguration.current
  return configuration.keyboard == Configuration.KEYBOARD_QWERTY &&
    configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
}
