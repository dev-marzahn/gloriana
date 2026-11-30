package dev.marzahn.gloriana.ui.chats

internal const val EXCERPT_GRAPHEME_CLUSTERS = 200

private const val CLUSTERS_PER_GAP = 1
private const val CLUSTERS_PER_IMAGE = 1

sealed interface ExcerptPart {
  data class Words(val text: String) : ExcerptPart

  data object Image : ExcerptPart
}

internal data class GraphemeCut(val text: String, val clusters: Int)

internal expect fun firstGraphemeClusters(text: String, count: Int): GraphemeCut

internal fun excerptOf(text: String): List<ExcerptPart> {
  val read = splitMessage(text).read(
    words = { words -> foldedWhiteSpace(words).takeIf { it.isNotEmpty() }?.let(ExcerptPart::Words) },
    image = { ExcerptPart.Image },
  )
  return cutToClusters(read.filterNotNull(), EXCERPT_GRAPHEME_CLUSTERS)
}

private fun cutToClusters(parts: List<ExcerptPart>, clusters: Int): List<ExcerptPart> = buildList {
  var left = clusters
  for (part in parts) {
    if (isNotEmpty()) left -= CLUSTERS_PER_GAP
    if (left <= 0) break
    val (kept, used) = part.cutTo(left)
    add(kept)
    left -= used
  }
}

private fun ExcerptPart.cutTo(clusters: Int): Pair<ExcerptPart, Int> = when (this) {
  ExcerptPart.Image -> this to CLUSTERS_PER_IMAGE
  is ExcerptPart.Words -> firstGraphemeClusters(text, clusters).let { ExcerptPart.Words(it.text) to it.clusters }
}

private fun foldedWhiteSpace(text: String): String = buildString {
  var gap = false
  text.forEach { char ->
    if (char.isWhitespace()) {
      gap = isNotEmpty()
    } else {
      if (gap) append(' ')
      gap = false
      append(char)
    }
  }
}
