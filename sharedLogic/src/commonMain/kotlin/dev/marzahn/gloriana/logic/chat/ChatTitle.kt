package dev.marzahn.gloriana.logic.chat

import kotlin.jvm.JvmInline

const val CHAT_TITLE_MAX_LENGTH = 100

internal const val LINE_SEPARATOR = 0x2028
internal const val PARAGRAPH_SEPARATOR = 0x2029
private val LineBreak = Regex("\r\n|[\r\n${Char(LINE_SEPARATOR)}${Char(PARAGRAPH_SEPARATOR)}]")

@JvmInline
value class ChatTitle private constructor(val text: String) {
  companion object {
    fun check(typed: String): ChatTitleCheck {
      val trimmed = oneLine(typed).trim()
      val length = trimmed.codePointLength()
      return when {
        trimmed.isEmpty() -> ChatTitleCheck.Empty
        length > CHAT_TITLE_MAX_LENGTH -> ChatTitleCheck.TooLong(length)
        else -> ChatTitleCheck.Valid(ChatTitle(trimmed), length)
      }
    }

    fun oneLine(typed: String): String = typed.replace(LineBreak, " ")
  }
}

sealed interface ChatTitleCheck {
  val length: Int

  data class Valid(val title: ChatTitle, override val length: Int) : ChatTitleCheck

  data object Empty : ChatTitleCheck {
    override val length: Int get() = 0
  }

  data class TooLong(override val length: Int) : ChatTitleCheck
}

private fun String.codePointLength(): Int =
  indices.count { index -> !(this[index].isLowSurrogate() && index > 0 && this[index - 1].isHighSurrogate()) }
