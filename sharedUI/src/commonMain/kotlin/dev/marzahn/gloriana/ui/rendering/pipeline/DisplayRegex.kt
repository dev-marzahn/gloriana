package dev.marzahn.gloriana.ui.rendering.pipeline

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.regexscripts.DisplayRegexRunner

sealed interface DisplayRegexResult {
  data class Applied(val text: String, val errors: List<String> = emptyList()) : DisplayRegexResult

  data class Failed(val message: String) : DisplayRegexResult
}

fun interface DisplayRegex {
  suspend fun apply(swipe: MessageSwipe, chat: Chat): DisplayRegexResult

  companion object {
    val Identity: DisplayRegex = DisplayRegex { swipe, _ -> DisplayRegexResult.Applied(swipe.text) }
  }
}

class LibraryDisplayRegex(private val runner: DisplayRegexRunner) : DisplayRegex {
  override suspend fun apply(swipe: MessageSwipe, chat: Chat): DisplayRegexResult {
    val snapshot = runner.prepareChat(chat)
    val result = runner.apply(swipe.messageId, swipe.swipeIndex, swipe.text, snapshot)
    return DisplayRegexResult.Applied(result.text, result.errors.map { it.describe() })
  }
}
