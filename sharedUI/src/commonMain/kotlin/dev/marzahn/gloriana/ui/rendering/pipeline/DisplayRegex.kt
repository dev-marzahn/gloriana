package dev.marzahn.gloriana.ui.rendering.pipeline

import dev.marzahn.gloriana.logic.chat.Chat

sealed interface DisplayRegexResult {
  data class Applied(val text: String) : DisplayRegexResult

  data class Failed(val message: String) : DisplayRegexResult
}

fun interface DisplayRegex {
  suspend fun apply(swipe: MessageSwipe, chat: Chat): DisplayRegexResult

  companion object {
    val Identity: DisplayRegex = DisplayRegex { swipe, _ -> DisplayRegexResult.Applied(swipe.text) }
  }
}
