package dev.marzahn.gloriana.ui.chats

import java.text.BreakIterator

internal actual fun firstGraphemeClusters(text: String, count: Int): GraphemeCut {
  val clusters = BreakIterator.getCharacterInstance()
  clusters.setText(text)
  var end = 0
  repeat(count) { taken ->
    val next = clusters.next()
    if (next == BreakIterator.DONE) return GraphemeCut(text, taken)
    end = next
  }
  return GraphemeCut(text.substring(0, end), count)
}
