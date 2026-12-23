package dev.marzahn.gloriana.ui.testing

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.KeyInjectionScope
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.test.withKeysDown
import dev.marzahn.gloriana.ui.components.commandKeyIsMeta

internal val commandKey = if (commandKeyIsMeta) Key.MetaLeft else Key.CtrlLeft

@OptIn(ExperimentalTestApi::class)
internal fun KeyInjectionScope.strikeWithinTheFrame(key: Key) {
  keyDown(key)
  keyUp(key)
}

@OptIn(ExperimentalTestApi::class)
internal fun KeyInjectionScope.undoWithinTheFrame() = withKeyDown(commandKey) { strikeWithinTheFrame(Key.Z) }

@OptIn(ExperimentalTestApi::class)
internal fun KeyInjectionScope.redoWithinTheFrame() =
  withKeysDown(listOf(commandKey, Key.ShiftLeft)) { strikeWithinTheFrame(Key.Z) }
