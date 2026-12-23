package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import kotlinx.coroutines.launch

internal expect fun plainTextClip(text: String): ClipEntry

internal expect val copyShowsItsOwnConfirmation: Boolean

internal expect val keyboardAndPointerFirst: Boolean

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
