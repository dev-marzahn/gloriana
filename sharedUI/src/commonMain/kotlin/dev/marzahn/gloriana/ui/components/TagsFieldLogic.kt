package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import dev.marzahn.gloriana.logic.tags.TagWithCount

internal const val TAG_SEPARATOR = ','
private const val MAX_SUGGESTIONS = 6

fun parseTagsText(text: String): List<String> =
  text.split(TAG_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }

fun formatTagsText(tags: List<String>): String = tags.joinToString(", ")

internal fun addTagNormalized(
  current: List<String>,
  raw: String,
  knownTags: List<TagWithCount>,
): List<String> {
  val trimmed = raw.trim()
  val canonical = knownTags.firstOrNull { it.tag.name.equals(trimmed, ignoreCase = true) }?.tag?.name ?: trimmed
  val duplicate = trimmed.isEmpty() || current.any { it.equals(canonical, ignoreCase = true) }
  return if (duplicate) current else current + canonical
}

internal fun tagSuggestionsFor(
  query: String,
  current: List<String>,
  knownTags: List<TagWithCount>,
): List<TagWithCount> {
  val trimmed = query.trim()
  if (trimmed.isEmpty()) return emptyList()
  val existingKeys = current.mapTo(hashSetOf()) { it.lowercase() }
  return knownTags
    .filter { it.tag.name.lowercase() !in existingKeys && it.tag.name.contains(trimmed, ignoreCase = true) }
    .sortedWith(
      compareByDescending<TagWithCount> { it.tag.name.startsWith(trimmed, ignoreCase = true) }
        .thenBy { it.tag.name.lowercase() }
        .thenBy { it.tag.name },
    )
    .take(MAX_SUGGESTIONS)
}

internal class TagsInputState {
  var typing by mutableStateOf("")
  var selectedLast by mutableStateOf(false)
  var suggestionsDismissed by mutableStateOf(false)
  var highlightedIndex by mutableIntStateOf(-1)
  var hadFocus by mutableStateOf(false)

  fun resetInput() {
    typing = ""
    selectedLast = false
    suggestionsDismissed = false
    highlightedIndex = -1
  }
}

internal fun handleTypedTagValue(
  state: TagsInputState,
  next: String,
  tags: List<String>,
  knownTags: List<TagWithCount>,
  onChange: (List<String>) -> Unit,
) {
  state.selectedLast = false
  state.suggestionsDismissed = false
  state.highlightedIndex = -1
  if (TAG_SEPARATOR in next) {
    val parts = next.split(TAG_SEPARATOR)
    var acc = tags
    for (i in 0 until parts.lastIndex) {
      acc = addTagNormalized(acc, parts[i], knownTags)
    }
    state.typing = parts.last()
    if (acc != tags) onChange(acc)
  } else {
    state.typing = next
  }
}

internal fun handleTagKeyEvent(
  event: KeyEvent,
  enabled: Boolean,
  state: TagsInputState,
  tags: List<String>,
  menuOptions: Int,
  onEnter: () -> Unit,
  onChange: (List<String>) -> Unit,
): Boolean {
  if (event.type != KeyEventType.KeyDown || !enabled) return false
  return when (event.key) {
    Key.Enter, Key.NumPadEnter -> true.also { onEnter() }
    Key.DirectionDown -> moveHighlight(state, delta = 1, menuOptions)
    Key.DirectionUp -> moveHighlight(state, delta = -1, menuOptions)
    Key.Escape -> dismissSuggestions(state, menuOptions)
    Key.Backspace -> handleBackspaceOnEmpty(state, tags, onChange)
    else -> false
  }
}

private fun moveHighlight(state: TagsInputState, delta: Int, menuOptions: Int): Boolean {
  if (menuOptions <= 0) return false
  state.highlightedIndex = (state.highlightedIndex + delta).coerceIn(0, menuOptions - 1)
  return true
}

private fun dismissSuggestions(state: TagsInputState, menuOptions: Int): Boolean {
  if (menuOptions <= 0) return false
  state.suggestionsDismissed = true
  state.highlightedIndex = -1
  return true
}

private fun handleBackspaceOnEmpty(
  state: TagsInputState,
  tags: List<String>,
  onChange: (List<String>) -> Unit,
): Boolean {
  val canRemove = state.typing.isEmpty() && tags.isNotEmpty()
  if (canRemove) {
    if (state.selectedLast) {
      state.selectedLast = false
      onChange(tags.dropLast(1))
    } else {
      state.selectedLast = true
    }
  }
  return canRemove
}

internal data class TagMenuModel(
  val query: String,
  val suggestions: List<TagWithCount>,
  val showAddNew: Boolean,
  val expanded: Boolean,
) {
  val totalOptions: Int get() = suggestions.size + if (showAddNew) 1 else 0
  val activeOptions: Int get() = if (expanded) totalOptions else 0

  fun optionAt(index: Int): String? =
    suggestions.getOrNull(index)?.tag?.name ?: query.takeIf { showAddNew && index == suggestions.size }
}

internal fun tagMenuModel(
  rawTyping: String,
  tags: List<String>,
  knownTags: List<TagWithCount>,
  enabled: Boolean,
  dismissed: Boolean,
): TagMenuModel {
  val trimmed = rawTyping.trim()
  val suggestions = tagSuggestionsFor(trimmed, tags, knownTags)
  val hasExact = trimmed.isNotEmpty() && (
    knownTags.any { it.tag.name.equals(trimmed, ignoreCase = true) } ||
      tags.any { it.equals(trimmed, ignoreCase = true) }
    )
  val showAddNew = trimmed.isNotEmpty() && !hasExact
  val total = suggestions.size + if (showAddNew) 1 else 0
  return TagMenuModel(
    query = trimmed,
    suggestions = suggestions,
    showAddNew = showAddNew,
    expanded = enabled && trimmed.isNotEmpty() && !dismissed && total > 0,
  )
}

internal fun highlightedMatch(text: String, query: String, accentColor: Color): AnnotatedString {
  val needle = query.trim()
  val start = if (needle.isEmpty()) -1 else text.indexOf(needle, ignoreCase = true)
  return if (start < 0) {
    AnnotatedString(text)
  } else {
    buildAnnotatedString {
      append(text.substring(0, start))
      withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.SemiBold)) {
        append(text.substring(start, start + needle.length))
      }
      append(text.substring(start + needle.length))
    }
  }
}
