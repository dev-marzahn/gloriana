package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.ui.picker.PickerCurrent
import dev.marzahn.gloriana.ui.picker.PickerOptions
import org.jetbrains.compose.resources.StringResource
import kotlin.uuid.Uuid

class PickerItem(val id: Uuid, val name: String, val line: String?, val showDefaultMark: Boolean)

fun pickerOptions(
  items: List<PickerItem>,
  currentId: Uuid?,
  currentHeading: StringResource,
): PickerOptions<PickerItem> =
  PickerOptions(
    items,
    key = { it.id },
    name = { it.name },
    line = { it.line },
    current = PickerCurrent(currentHeading) { it.id == currentId },
  )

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
