package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed

internal expect val commandKeyIsMeta: Boolean

internal expect val altBackspaceUndoes: Boolean

internal val KeyEvent.isCommandPressed: Boolean get() = if (commandKeyIsMeta) isMetaPressed else isCtrlPressed

internal val PointerKeyboardModifiers.isCommandPressed: Boolean
  get() = if (commandKeyIsMeta) isMetaPressed else isCtrlPressed

internal fun KeyEvent.isPress(key: Key): Boolean = type == KeyEventType.KeyDown && this.key == key
