package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.CHAT_TITLE_MAX_LENGTH
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.fork_title
import org.jetbrains.compose.resources.getString

private const val ELLIPSIS = "…"

internal suspend fun forkTitle(original: String): String {
  val suffix = getString(Res.string.fork_title, "")
  val maxBase = (CHAT_TITLE_MAX_LENGTH - suffix.codePointCount()).coerceAtLeast(0)
  return when {
    suffix.isNotEmpty() && original.endsWith(suffix) -> original
    original.codePointCount() <= maxBase -> getString(Res.string.fork_title, original)
    else -> {
      val trimmed = original.takeCodePoints((maxBase - 1).coerceAtLeast(0)).trimEnd()
      getString(Res.string.fork_title, "$trimmed$ELLIPSIS")
    }
  }
}

private fun String.codePointCount(): Int =
  indices.count { index -> !(this[index].isLowSurrogate() && index > 0 && this[index - 1].isHighSurrogate()) }

private fun String.takeCodePoints(limit: Int): String {
  if (limit <= 0) return ""
  var count = 0
  var index = 0
  while (index < length && count < limit) {
    val step = if (this[index].isHighSurrogate() && index + 1 < length && this[index + 1].isLowSurrogate()) 2 else 1
    index += step
    count++
  }
  return substring(0, index)
}
