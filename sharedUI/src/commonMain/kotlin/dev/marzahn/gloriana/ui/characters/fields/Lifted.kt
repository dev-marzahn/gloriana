package dev.marzahn.gloriana.ui.characters.fields

internal sealed interface Lifted {
  data class Run(val inlines: List<Inline>) : Lifted

  data class Picture(val image: FieldBlock.Image) : Lifted
}

internal fun List<Inline>.liftedImages(): List<Lifted> = flatMap(Inline::lifted).joinedRuns()

private fun Inline.lifted(): List<Lifted> {
  val children = nested
  return when {
    this is Inline.Image -> listOf(Lifted.Picture(FieldBlock.Image(url, alt)))
    children == null -> listOf(Lifted.Run(listOf(this)))
    else -> children.liftedImages().map { piece ->
      when (piece) {
        is Lifted.Run -> Lifted.Run(listOf(rewrapped(piece.inlines)))
        is Lifted.Picture -> piece
      }
    }
  }
}

private fun List<Lifted>.joinedRuns(): List<Lifted> = fold(mutableListOf()) { joined, piece ->
  val last = joined.lastOrNull()
  if (piece is Lifted.Run && last is Lifted.Run) {
    joined[joined.lastIndex] = Lifted.Run(last.inlines + piece.inlines)
  } else {
    joined += piece
  }
  joined
}

internal fun List<Lifted>.blocks(asBlock: (List<Inline>) -> FieldBlock): List<FieldBlock> = mapNotNull { piece ->
  when (piece) {
    is Lifted.Picture -> piece.image
    is Lifted.Run -> piece.inlines.trimmedText().takeUnless { it.all(Inline::isBlank) }?.let(asBlock)
  }
}

internal val List<Lifted>.pictures: List<FieldBlock.Image>
  get() = filterIsInstance<Lifted.Picture>().map(Lifted.Picture::image)

internal val List<Lifted>.words: List<Inline>
  get() = filterIsInstance<Lifted.Run>().flatMap(Lifted.Run::inlines).trimmedText()
