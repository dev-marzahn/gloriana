package dev.marzahn.gloriana.ui.chats

import kotlin.uuid.Uuid

class PickerItem(val id: Uuid, val name: String, val line: String?, val isDefault: Boolean)

class PickerMatch(val item: PickerItem, val inName: IntRange?, val inLine: IntRange?)

sealed interface PickerList {
  val total: Int

  class Browsing(val current: PickerItem?, val all: List<PickerItem>) : PickerList {
    override val total: Int get() = all.size
  }

  class Searching(val query: String, val matches: List<PickerMatch>, override val total: Int) : PickerList
}

fun pickerList(items: List<PickerItem>, currentId: Uuid?, query: String): PickerList {
  val needle = query.trim()
  if (needle.isEmpty()) return PickerList.Browsing(items.firstOrNull { it.id == currentId }, items)
  val matches = items.mapNotNull { item ->
    val inName = item.name.rangeOf(needle)
    val inLine = item.line?.rangeOf(needle)
    if (inName == null && inLine == null) null else PickerMatch(item, inName, inLine)
  }
  return PickerList.Searching(needle, matches, items.size)
}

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

fun String.rangeOf(needle: String): IntRange? {
  val start = indexOf(needle, ignoreCase = true)
  return if (start < 0) null else start until start + needle.length
}
