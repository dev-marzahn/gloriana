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
import dev.marzahn.gloriana.logic.tags.tagKey

internal const val TAG_SEPARATOR = ','
private const val MAX_SUGGESTIONS = 6

sealed interface TagVocabulary {
  val knownTags: List<TagWithCount>

  fun resolve(raw: String): String?

  fun isKnown(tag: String): Boolean

  data class Open(override val knownTags: List<TagWithCount>) : TagVocabulary {
    override fun resolve(raw: String): String? {
      val trimmed = raw.trim()
      val key = tagKey(trimmed)
      if (key.isEmpty()) return null
      return knownTags.firstOrNull { tagKey(it.tag.name) == key }?.tag?.name ?: trimmed
    }

    override fun isKnown(tag: String): Boolean = true
  }

  data class LibraryOnly(
    val loadedTags: List<TagWithCount>?,
    val unknownTagMessage: String,
  ) : TagVocabulary {
    override val knownTags: List<TagWithCount> = loadedTags.orEmpty()
    val knownKeys: Set<String>? = loadedTags?.mapTo(hashSetOf()) { tagKey(it.tag.name) }

    override fun resolve(raw: String): String? {
      val key = tagKey(raw)
      if (key.isEmpty()) return null
      return knownTags.firstOrNull { tagKey(it.tag.name) == key }?.tag?.name
    }

    override fun isKnown(tag: String): Boolean = knownKeys == null || tagKey(tag) in knownKeys
  }
}

fun parseTagsText(text: String): List<String> =
  text.split(TAG_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }

fun formatTagsText(tags: List<String>): String = tags.joinToString(", ")

internal fun addTagNormalized(
  current: List<String>,
  raw: String,
  vocabulary: TagVocabulary,
): List<String> {
  val canonical = vocabulary.resolve(raw) ?: return current
  val canonicalKey = tagKey(canonical)
  return if (current.any { tagKey(it) == canonicalKey }) current else current + canonical
}

internal fun tagSuggestionsFor(
  query: String,
  current: List<String>,
  knownTags: List<TagWithCount>,
): List<TagWithCount> {
  val trimmed = query.trim()
  if (trimmed.isEmpty()) return emptyList()
  val existingKeys = current.mapTo(hashSetOf(), ::tagKey)
  return knownTags
    .filter { tagKey(it.tag.name) !in existingKeys && it.tag.name.contains(trimmed, ignoreCase = true) }
    .sortedWith(
      compareByDescending<TagWithCount> { it.tag.name.startsWith(trimmed, ignoreCase = true) }
        .thenBy { tagKey(it.tag.name) }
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

  fun commit(
    raw: String,
    tags: List<String>,
    vocabulary: TagVocabulary,
    onChange: (List<String>) -> Unit,
  ) {
    val canonical = vocabulary.resolve(raw)
    if (canonical == null) {
      if (raw.isBlank()) resetInput()
      return
    }
    val canonicalKey = tagKey(canonical)
    resetInput()
    if (tags.none { tagKey(it) == canonicalKey }) onChange(tags + canonical)
  }
}

internal fun handleTypedTagValue(
  state: TagsInputState,
  next: String,
  tags: List<String>,
  vocabulary: TagVocabulary,
  onChange: (List<String>) -> Unit,
) {
  state.selectedLast = false
  state.suggestionsDismissed = false
  state.highlightedIndex = -1
  if (TAG_SEPARATOR in next) {
    val parts = next.split(TAG_SEPARATOR)
    var acc = tags
    for (i in 0 until parts.lastIndex) {
      acc = addTagNormalized(acc, parts[i], vocabulary)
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
  enabled: Boolean,
  dismissed: Boolean,
  vocabulary: TagVocabulary,
): TagMenuModel {
  val trimmed = rawTyping.trim()
  val queryKey = tagKey(trimmed)
  val knownTags = vocabulary.knownTags
  val suggestions = tagSuggestionsFor(trimmed, tags, knownTags)
  val hasExact = queryKey.isNotEmpty() && (
    knownTags.any { tagKey(it.tag.name) == queryKey } ||
      tags.any { tagKey(it) == queryKey }
    )
  val showAddNew = vocabulary is TagVocabulary.Open && trimmed.isNotEmpty() && !hasExact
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
