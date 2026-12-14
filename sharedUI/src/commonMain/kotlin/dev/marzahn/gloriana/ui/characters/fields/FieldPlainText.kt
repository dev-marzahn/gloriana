package dev.marzahn.gloriana.ui.characters.fields

private val CollapseWhitespace = Regex("\\s+")

fun List<FieldBlock>.plainText(): String =
  flatMap(FieldBlock::plainTextParts)
    .joinToString(" ")
    .replace(CollapseWhitespace, " ")
    .trim()

private fun FieldBlock.plainTextParts(): List<String> = when (this) {
  is FieldBlock.Paragraph -> nonBlankPart(inlines.inlinePlainText())
  is FieldBlock.Heading -> nonBlankPart(inlines.inlinePlainText())
  is FieldBlock.ItemList -> items.flatMap { it.blocks.flatMap(FieldBlock::plainTextParts) }
  is FieldBlock.Quote -> blocks.flatMap(FieldBlock::plainTextParts)
  is FieldBlock.Preformatted -> nonBlankPart(text)
  is FieldBlock.Details -> nonBlankPart(summary.inlinePlainText()) + blocks.flatMap(FieldBlock::plainTextParts)
  is FieldBlock.AsWritten -> nonBlankPart(text)
  FieldBlock.Rule, is FieldBlock.Image -> emptyList()
}

private fun List<Inline>.inlinePlainText(): String = joinToString(separator = "", transform = Inline::plainText)

private fun Inline.plainText(): String = when (this) {
  is Inline.Text -> text
  is Inline.Styled -> children.inlinePlainText()
  is Inline.Link -> children.inlinePlainText()
  is Inline.Colored -> children.inlinePlainText()
  is Inline.Quoted -> "“${children.inlinePlainText()}”"
  is Inline.Code -> text
  is Inline.Keyboard -> text
  is Inline.Ruby -> base
  is Inline.AsWritten -> text
  Inline.LineBreak -> " "
  is Inline.Image -> ""
}

private fun nonBlankPart(text: String): List<String> = listOf(text.trim()).filter { it.isNotEmpty() }
