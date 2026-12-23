package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import dev.marzahn.gloriana.ui.components.commandKeyIsMeta

internal actual val KeyEvent.holdsOnlyCommandAndShift: Boolean
  get() {
    val onlyCommand = if (commandKeyIsMeta) isMetaPressed && !isCtrlPressed else isCtrlPressed && !isMetaPressed
    val altOrAltGraph = isAltPressed || awtEventOrNull?.isAltGraphDown == true
    return onlyCommand && isShiftPressed && !altOrAltGraph
  }
