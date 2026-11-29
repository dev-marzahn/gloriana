package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.ui.picker.PickerOptions
import kotlin.uuid.Uuid

class PickerItem(val id: Uuid, val name: String, val line: String?, val isDefault: Boolean)

fun pickerOptions(items: List<PickerItem>, currentId: Uuid?): PickerOptions<PickerItem> =
  PickerOptions(items, key = { it.id }, isCurrent = { it.id == currentId }, name = { it.name }, line = { it.line })

class Snippet(val text: String, val match: IntRange?)

private const val SNIPPET_LEAD = 32
private const val ELLIPSIS = "…"

fun snippetAround(text: String, match: IntRange?): Snippet {
  val start = match?.let { snippetStart(text, it) } ?: 0
  if (match == null || start == 0) return Snippet(text, match)
  val shift = start - ELLIPSIS.length
  return Snippet(ELLIPSIS + text.substring(start), (match.first - shift)..(match.last - shift))
}

private fun snippetStart(text: String, match: IntRange): Int {
  if (match.first <= SNIPPET_LEAD) return 0
  return text.lastIndexOf(' ', match.first - SNIPPET_LEAD) + 1
}
