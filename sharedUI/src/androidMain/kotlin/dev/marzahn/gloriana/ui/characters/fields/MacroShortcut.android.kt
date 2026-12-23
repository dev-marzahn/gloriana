package dev.marzahn.gloriana.ui.characters.fields

import android.view.KeyEvent.META_CTRL_ON
import android.view.KeyEvent.META_SHIFT_ON
import androidx.compose.ui.input.key.KeyEvent

internal actual val KeyEvent.holdsOnlyCommandAndShift: Boolean
  get() = nativeKeyEvent.hasModifiers(META_CTRL_ON or META_SHIFT_ON)
