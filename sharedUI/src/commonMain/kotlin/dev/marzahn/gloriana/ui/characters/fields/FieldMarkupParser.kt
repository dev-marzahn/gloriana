package dev.marzahn.gloriana.ui.characters.fields

import dev.marzahn.gloriana.ui.rendering.tree.MAX_NESTING
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.markdownNesting

fun parseFieldMarkup(source: String): List<FieldBlock> {
  if (markdownNesting(source) > MAX_NESTING) return listOf(FieldBlock.AsWritten(source))
  val writtenMarker = deterministicMarker(source)
  val rawText = liftRawTextElements(source, writtenMarker)
  val html = markdownToHtml(rawText.source, writtenMarker)
  val tree = RenderTree.parsePositionedHtml(html)
  return FieldBlocks(writtenMarker).blocks(writtenTree(tree, rawText.elements))
}

private fun deterministicMarker(source: String): String =
  generateSequence(0) { it + 1 }.map { "data-written-$it" }.first { it !in source }

internal class FieldBlocks(private val writtenMarker: String) {
  private val inlines = FieldInlines(writtenMarker)

  fun blocks(parts: List<Part>): List<FieldBlock> {
    val result = mutableListOf<FieldBlock>()
    val pending = mutableListOf<Part>()
    fun flush() {
      result += paragraphs(pending)
      pending.clear()
    }
    parts.forEach { part ->
      when {
        part is Part.Tag && part.name in BlockTags -> {
          flush()
          result += block(part)
        }
        part is Part.Tag && part.name !in ListedTags && part.holdsBlocks() -> {
          flush()
          result += unlistedWrapper(part)
        }
        else -> pending += part
      }
    }
    flush()
    return result
  }

  private fun unlistedWrapper(tag: Part.Tag): List<FieldBlock> =
    listOf(FieldBlock.AsWritten(tag.start)) + blocks(tag.children) + listOfNotNull(tag.end?.let(FieldBlock::AsWritten))

  private fun paragraphs(parts: List<Part>): List<FieldBlock> =
    if (parts.all { it is Part.Text && it.text.isBlank() }) {
      emptyList()
    } else {
      inlines.of(parts).liftedImages().blocks(FieldBlock::Paragraph)
    }

  private fun block(tag: Part.Tag): List<FieldBlock> {
    val level = HeadingLevels[tag.name]
    val structural = StructuralBlocksByTag[tag.name]
    return when {
      level != null -> inlines.of(tag.children).liftedImages().blocks { FieldBlock.Heading(level, it) }
      structural != null -> structuralBlock(structural, tag)
      else -> blocks(tag.children)
    }
  }

  private fun structuralBlock(kind: StructuralBlock, tag: Part.Tag): List<FieldBlock> = when (kind) {
    StructuralBlock.Rule -> listOf(FieldBlock.Rule)
    StructuralBlock.UnorderedList -> listOf(itemList(tag, ordered = false))
    StructuralBlock.OrderedList -> listOf(itemList(tag, ordered = true))
    StructuralBlock.Quote -> listOf(FieldBlock.Quote(blocks(tag.children)))
    StructuralBlock.Preformatted -> listOf(preformatted(tag))
    StructuralBlock.Details -> details(tag)
  }

  private fun preformatted(tag: Part.Tag): FieldBlock {
    val text = plainText(tag.children).removeSuffix("\n")
    return if (writtenMarker in tag.attributes) FieldBlock.AsWritten(text) else FieldBlock.Preformatted(text)
  }

  private fun itemList(tag: Part.Tag, ordered: Boolean): FieldBlock.ItemList = FieldBlock.ItemList(
    ordered = ordered,
    start = tag.attribute("start").toIntOrNull() ?: 1,
    items = tag.children.filterIsInstance<Part.Tag>().filter { it.name == "li" }.map(::listItem),
  )

  private fun listItem(item: Part.Tag): ListItem {
    val box = item.children.filterIsInstance<Part.Tag>().firstOrNull(Part.Tag::isCheckbox)
    val content = if (box == null) item.children else item.children.filterNot { it === box }
    val mark = box?.let { if ("checked" in it.attributes) TaskMark.Done else TaskMark.Open }
    return ListItem(mark, blocks(content))
  }

  private fun details(tag: Part.Tag): List<FieldBlock> {
    val summaryTag = tag.children.filterIsInstance<Part.Tag>().firstOrNull { it.name == "summary" }
    val body = if (summaryTag == null) tag.children else tag.children.filterNot { it === summaryTag }
    val summary = summaryTag?.let { inlines.of(it.children).liftedImages() }
    return summary?.pictures.orEmpty() + FieldBlock.Details(summary?.words.orEmpty(), blocks(body))
  }
}

private fun Part.Tag.isCheckbox(): Boolean = name == "input" && attribute("type").equals("checkbox", ignoreCase = true)

private fun Part.Tag.holdsBlocks(): Boolean =
  children.any { it is Part.Tag && (it.name in BlockTags || it.holdsBlocks()) }
