package dev.marzahn.gloriana.logic.connection.api

import dev.marzahn.gloriana.logic.connection.MASK
import dev.marzahn.gloriana.logic.files.readAtMost
import io.ktor.utils.io.ByteReadChannel
import kotlinx.io.readString

internal const val ERROR_BODY_MAX_CHARACTERS = 8_192

private const val MASKED_INSIDE_WORDS_FROM_LENGTH = 8
private const val UTF8_MAX_BYTES_PER_CHAR = 3L

internal class Scrubber(secrets: Set<String>) {
  private val insideWords = secrets.filter { it.length >= MASKED_INSIDE_WORDS_FROM_LENGTH }
  private val standingAlone = secrets.filter { it.length in 1 until MASKED_INSIDE_WORDS_FROM_LENGTH }

  private val longestEcho: Int = LONGEST_ASCII_ESCAPE * (secrets.maxOfOrNull(String::length) ?: 0) + LONGEST_ESCAPE

  private val bytesHoldingTheCutAndAnEchoAcrossIt: Long =
    UTF8_MAX_BYTES_PER_CHAR * (ERROR_BODY_MAX_CHARACTERS + longestEcho)

  fun scrub(text: String): String = scrubbedUpTo(text.length, text)

  fun errorBody(text: String): HostErrorBody = if (text.length <= ERROR_BODY_MAX_CHARACTERS) {
    HostErrorBody(scrub(text), hostMessageOf(text, ::scrub))
  } else {
    HostErrorBody(scrubbedUpTo(ERROR_BODY_MAX_CHARACTERS, text), message = null)
  }

  suspend fun errorBody(body: ByteReadChannel): HostErrorBody =
    errorBody(body.readAtMost(bytesHoldingTheCutAndAnEchoAcrossIt).readString())

  private fun scrubbedUpTo(end: Int, text: String): String = buildString {
    var maskedUntil = 0
    var escape: HostCharacter? = null
    for (index in 0 until end) {
      val before = escape?.takeIf { it.end == index }?.character ?: text.getOrNull(index - 1)
      if (index >= (escape?.end ?: 0)) escape = escapeAt(text, index)
      val echoEnd = echoEndAt(text, index, before)
      if (echoEnd != null) {
        if (index >= maskedUntil) append(MASK)
        maskedUntil = maxOf(maskedUntil, echoEnd)
      }
      if (index >= maskedUntil) append(text[index])
    }
  }

  private fun echoEndAt(text: String, start: Int, before: Char?): Int? {
    val inside = insideWords.mapNotNull { echoEnd(it, text, start) }
    val alone = if (before.isInAWord()) {
      emptyList()
    } else {
      standingAlone.mapNotNull { echoEnd(it, text, start) }.filterNot { readCharacterAt(text, it).isInAWord() }
    }
    return (inside + alone).maxOrNull()
  }
}

private fun Char?.isInAWord(): Boolean = this != null && isLetterOrDigit()

private val literalFirst = listOf(::literalAt, ::escapeAt)
private val escapeFirst = literalFirst.asReversed()

private fun echoEnd(secret: String, text: String, start: Int): Int? =
  listOf(literalFirst, escapeFirst).firstNotNullOfOrNull { readings ->
    secret.fold(start) { at, character ->
      readings.firstNotNullOfOrNull { read -> read(text, at)?.takeIf { it.character == character } }?.end
        ?: return@firstNotNullOfOrNull null
    }
  }
