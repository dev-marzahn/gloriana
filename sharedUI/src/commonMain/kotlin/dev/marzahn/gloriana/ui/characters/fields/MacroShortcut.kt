package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import dev.marzahn.gloriana.ui.components.isPress

internal expect val KeyEvent.holdsOnlyCommandAndShift: Boolean

internal val KeyEvent.opensAllMacros: Boolean get() = isPress(Key.J) && holdsOnlyCommandAndShift
