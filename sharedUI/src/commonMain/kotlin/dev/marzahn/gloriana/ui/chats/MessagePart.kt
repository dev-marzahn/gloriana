package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.ui.characters.fields.ImageMark
import dev.marzahn.gloriana.ui.characters.fields.imageMarks
import dev.marzahn.gloriana.ui.theme.Highlights

private const val OBJECT_REPLACEMENT_CODE = 0xFFFC
private val ObjectReplacement = Char(OBJECT_REPLACEMENT_CODE)

sealed interface MessagePart {
  data class Words(val range: IntRange) : MessagePart

  data class Image(val url: String, val alt: String) : MessagePart
}

class SplitMessage internal constructor(val parts: List<MessagePart>, imagesAsObjects: String) {
  private val marked = MarkedText(imagesAsObjects)

  fun highlightedWords(words: IntRange, highlights: Highlights): AnnotatedString =
    marked.highlighted(highlights, words)

  fun <T> read(words: (String) -> T, image: (MessagePart.Image) -> T): List<T> = parts.map { part ->
    when (part) {
      is MessagePart.Words -> words(marked.unstyled(part.range))
      is MessagePart.Image -> image(part)
    }
  }

  fun spokenText(imageWithoutAlt: String): String =
    read(words = { it }, image = { it.alt.ifBlank { imageWithoutAlt } }).joinToString(" ")
}

fun splitMessage(text: String): SplitMessage {
  val images = imageMarks(text)
  return SplitMessage(partsAround(text, images), imagesAsObjects(text, images))
}

private fun partsAround(text: String, images: List<ImageMark>): List<MessagePart> = buildList {
  var wordsStart = 0
  images.forEach { image ->
    addWords(text, wordsStart, image.range.first, trimStart = wordsStart > 0, trimEnd = true)
    add(MessagePart.Image(image.url, image.alt))
    wordsStart = image.range.last + 1
  }
  addWords(text, wordsStart, text.length, trimStart = wordsStart > 0, trimEnd = false)
}

private fun MutableList<MessagePart>.addWords(text: String, from: Int, to: Int, trimStart: Boolean, trimEnd: Boolean) {
  var start = from
  var end = to
  if (trimStart) while (start < end && text[start].isWhitespace()) start++
  if (trimEnd) while (end > start && text[end - 1].isWhitespace()) end--
  if ((start until end).any { !text[it].isWhitespace() }) add(MessagePart.Words(start until end))
}

private fun imagesAsObjects(text: String, images: List<ImageMark>): String {
  val scanned = text.toCharArray()
  images.forEach { scanned.fill(ObjectReplacement,it.range.first, it.range.last + 1) }
  return scanned.concatToString()
}
