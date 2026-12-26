package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import dev.marzahn.gloriana.ui.components.commandKeyIsMeta
import java.awt.Container
import java.awt.event.InputEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import java.awt.event.KeyEvent as AwtKeyEvent

private enum class Modifier { Ctrl, Shift, Alt, Meta }

class MacroShortcutTest {
  private val shortcut = setOf(if (commandKeyIsMeta) Modifier.Meta else Modifier.Ctrl, Modifier.Shift)

  @OptIn(InternalComposeUiApi::class)
  private fun press(key: Key, held: Set<Modifier>, native: AwtKeyEvent? = null) = KeyEvent(
    key,
    KeyEventType.KeyDown,
    isCtrlPressed = Modifier.Ctrl in held,
    isMetaPressed = Modifier.Meta in held,
    isAltPressed = Modifier.Alt in held,
    isShiftPressed = Modifier.Shift in held,
    nativeEvent = native,
  )

  @Test
  fun onlyExactlyItsTwoModifiersOpenAllMacros() {
    val everyCombination = Modifier.entries.fold(setOf(emptySet<Modifier>())) { sets, modifier ->
      sets + sets.map { it + modifier }
    }

    assertEquals(listOf(shortcut), everyCombination.filter { press(Key.J, it).opensAllMacros })
    assertFalse(press(Key.K, shortcut).opensAllMacros)
  }

  @Test
  fun altGraphHeldAsWellDoesNotOpenAllMacros() {
    val withAltGraph =
      AwtKeyEvent(Container(), AwtKeyEvent.KEY_PRESSED, 0, InputEvent.ALT_GRAPH_DOWN_MASK, AwtKeyEvent.VK_J, 'j')

    assertFalse(press(Key.J, shortcut, withAltGraph).opensAllMacros)
  }
}
