package dev.marzahn.gloriana.ui.rendering.native

import dev.marzahn.gloriana.ui.chats.hiddenNarrationMarks
import dev.marzahn.gloriana.ui.chats.narrationSpans

internal fun spokenNativeText(blocks: List<NativeBlock>, labels: NativeSpokenLabels): String =
  blocks.mapNotNull { spokenBlock(it, labels).takeIf(String::isNotBlank) }.joinToString(" ")

internal fun plainSummaryText(inlines: List<NativeInline>): String = flattenInlines(
  inlines = inlines,
  lineBreak = " ",
  includeQuotes = false,
  onCode = { it },
  onCheckbox = { "" },
  onAsWritten = { it },
).trim()

internal fun flattenInlines(
  inlines: List<NativeInline>,
  lineBreak: String,
  includeQuotes: Boolean,
  onCode: (String) -> String,
  onCheckbox: (Boolean) -> String,
  onAsWritten: (String) -> String,
): String = buildString {
  fun walk(items: List<NativeInline>) {
    items.forEach { item ->
      when (item) {
        is NativeInline.Text -> append(item.text)
        NativeInline.LineBreak -> append(lineBreak)
        is NativeInline.Code -> append(onCode(item.text))
        is NativeInline.Checkbox -> append(onCheckbox(item.checked))
        is NativeInline.AsWritten -> append(onAsWritten(item.text))
        is NativeInline.Span -> {
          if (includeQuotes && item.style.quoted) append('“')
          walk(item.children)
          if (includeQuotes && item.style.quoted) append('”')
        }
      }
    }
  }
  walk(inlines)
}

private fun spokenBlock(block: NativeBlock, labels: NativeSpokenLabels): String = when (block) {
  is NativeBlock.TextBlock -> spokenInlines(block.inlines, labels)
  is NativeBlock.Container -> spokenNativeText(block.blocks, labels)
  is NativeBlock.Quote -> spokenNativeText(block.blocks, labels)
  is NativeBlock.Preformatted -> block.text.trim()
  is NativeBlock.Rule -> ""
  is NativeBlock.ItemList -> spokenList(block, labels)
  is NativeBlock.Table -> spokenTable(block, labels)
  is NativeBlock.Details -> listOf(
    spokenInlines(block.summary, labels),
    spokenNativeText(block.blocks, labels),
  ).filter(String::isNotBlank).joinToString(" ")
  is NativeBlock.Image -> block.alt.ifBlank { labels.imageWithoutAlt }
  is NativeBlock.AsWritten -> block.text.trim()
}

private fun spokenList(list: NativeBlock.ItemList, labels: NativeSpokenLabels): String =
  list.items.mapNotNull { item ->
    val body = spokenNativeText(item.blocks, labels)
    val prefix = when (item.task) {
      TaskCheckbox.Checked -> labels.taskDone
      TaskCheckbox.Unchecked -> labels.taskNotDone
      null -> ""
    }
    listOf(prefix, body).filter(String::isNotBlank).joinToString(" ").takeIf(String::isNotBlank)
  }.joinToString(" ")

private fun spokenTable(table: NativeBlock.Table, labels: NativeSpokenLabels): String = buildList {
  table.caption?.let { add(spokenInlines(it, labels)) }
  table.rows.forEach { row ->
    row.cells.forEach { cell -> add(spokenNativeText(cell.blocks, labels)) }
  }
}.filter(String::isNotBlank).joinToString(" ")

private fun spokenInlines(inlines: List<NativeInline>, labels: NativeSpokenLabels): String {
  val scan = flattenInlines(
    inlines = inlines,
    lineBreak = " ",
    includeQuotes = true,
    onCode = { it },
    onCheckbox = { if (it) labels.taskDone else labels.taskNotDone },
    onAsWritten = { it },
  )
  val hidden = hiddenNarrationMarks(narrationSpans(scan))
  return buildString {
    scan.forEachIndexed { index, ch ->
      if (index !in hidden) append(ch)
    }
  }.trim()
}
