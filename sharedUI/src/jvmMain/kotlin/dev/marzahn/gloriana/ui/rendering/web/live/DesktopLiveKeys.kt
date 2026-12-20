package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import dev.marzahn.gloriana.ui.rendering.web.DesktopWebRenderer
import java.awt.EventQueue
import java.awt.event.KeyEvent as AwtKeyEvent

internal fun forwardDesktopKeyEvent(
  renderer: DesktopWebRenderer?,
  event: KeyEvent,
  taps: SectionTaps?,
  heldKeys: HeldKeys<AwtKeyEvent>,
): Boolean {
  val nativeEvent = event.nativeKeyEvent as? AwtKeyEvent
  val isNavigationEscape = event.key == Key.Tab || event.key == Key.Escape
  val handled = nativeEvent != null && renderer != null && !isNavigationEscape
  if (handled) {
    val read = taps?.takeIf { nativeEvent.activatesFocus() }?.let { activating ->
      SectionRead { onRead -> activating.activateFocused { EventQueue.invokeLater(onRead) } }
    }
    if (!heldKeys.hold(nativeEvent, read)) renderer.browser.sendKeyEvent(nativeEvent)
  }
  return handled
}

private fun AwtKeyEvent.activatesFocus(): Boolean =
  (keyCode == AwtKeyEvent.VK_ENTER && id == AwtKeyEvent.KEY_PRESSED) ||
    (keyCode == AwtKeyEvent.VK_SPACE && id == AwtKeyEvent.KEY_RELEASED)
