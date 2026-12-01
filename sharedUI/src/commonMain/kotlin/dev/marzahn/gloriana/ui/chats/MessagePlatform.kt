package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import kotlinx.coroutines.launch

internal expect fun plainTextClip(text: String): ClipEntry

internal expect val copyShowsItsOwnConfirmation: Boolean

internal expect val commandKeyIsMeta: Boolean

internal expect val keyboardAndPointerFirst: Boolean

internal val KeyEvent.isCommandPressed: Boolean get() = if (commandKeyIsMeta) isMetaPressed else isCtrlPressed

internal val PointerKeyboardModifiers.isCommandPressed: Boolean
  get() = if (commandKeyIsMeta) isMetaPressed else isCtrlPressed

private const val BETWEEN_MESSAGES = "\n\n"

@Composable
internal fun rememberMessageCopier(onCopy: (CopiedText) -> Unit): (List<ShownMessage>, CopiedText) -> Unit {
  val clipboard = LocalClipboard.current
  val scope = rememberCoroutineScope()
  return { asked, what ->
    val copied = asked.filter { it.copyable }
    if (copied.isNotEmpty()) {
      scope.launch {
        clipboard.setClipEntry(plainTextClip(copied.joinToString(BETWEEN_MESSAGES) { it.text }))
        onCopy(what)
      }
    }
  }
}
