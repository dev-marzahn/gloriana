package dev.marzahn.gloriana.ui.picker

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.NoSearchMatch
import dev.marzahn.gloriana.ui.components.rangeOf
import dev.marzahn.gloriana.ui.lists.topLevelListInset
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.picker_count
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

class PickerMatch<T>(val item: T, val inName: IntRange?, val inLine: IntRange?)

sealed interface PickerList<T> {
  val total: Int

  class Browsing<T>(val current: CurrentSlot<T>?, val all: List<T>, val leading: T? = null) : PickerList<T> {
    override val total: Int get() = all.size
  }

  class Searching<T>(val query: String, val matches: List<PickerMatch<T>>, override val total: Int) : PickerList<T>
}

class CurrentSlot<T>(val item: T, val heading: StringResource)

class PickerCurrent<T>(private val heading: StringResource?, val isCurrent: (T) -> Boolean) {
  fun slotAmong(items: List<T>): CurrentSlot<T>? =
    heading?.let { h -> items.firstOrNull(isCurrent)?.let { CurrentSlot(it, h) } }
}

class PickerOptions<T>(
  val items: List<T>,
  val key: (T) -> Any,
  private val name: (T) -> String?,
  private val line: (T) -> String?,
  private val current: PickerCurrent<T>? = null,
  private val leading: T? = null,
) {
  fun isCurrent(item: T): Boolean = current?.isCurrent(item) == true

  fun listFor(query: String): PickerList<T> {
    val needle = query.trim()
    if (needle.isEmpty()) return PickerList.Browsing(current?.slotAmong(items), items, leading)
    val searchable = if (leading != null) listOf(leading) + items else items
    val matches = searchable.mapNotNull { item ->
      val inName = name(item)?.rangeOf(needle)
      val inLine = line(item)?.rangeOf(needle)
      if (inName == null && inLine == null) null else PickerMatch(item, inName, inLine)
    }
    return PickerList.Searching(needle, matches, searchable.size)
  }
}

class PickerText(val search: PluralStringResource, val allHeading: StringResource, val noMatch: StringResource)

@Composable
fun <T> ColumnScope.SearchablePickerList(
  options: PickerOptions<T>,
  text: PickerText,
  modifier: Modifier = Modifier,
  row: @Composable (match: PickerMatch<T>, current: Boolean) -> Unit,
) {
  var query by rememberSaveable { mutableStateOf("") }
  val count = options.items.size
  PickerSearchField(query, { query = it }, pluralStringResource(text.search, count, count))
  val spacing = GlorianaTheme.spacing
  LazyColumn(
    modifier.weight(1f).fillMaxWidth(),
    contentPadding = PaddingValues(start = spacing.s8, end = spacing.s8, bottom = spacing.s16),
  ) {
    when (val list = options.listFor(query)) {
      is PickerList.Browsing -> browsingRows(list, options, text, row)
      is PickerList.Searching -> searchRows(list, options, text, row) { query = "" }
    }
  }
}

private fun <T> LazyListScope.browsingRows(
  list: PickerList.Browsing<T>,
  options: PickerOptions<T>,
  text: PickerText,
  row: @Composable (PickerMatch<T>, Boolean) -> Unit,
) {
  list.leading?.let { leading ->
    item(key = "leading") { row(PickerMatch(leading, null, null), options.isCurrent(leading)) }
  }
  list.current?.let { current ->
    item(key = "current-heading") { GroupLabel(stringResource(current.heading), topLevelListInset) }
    item(key = "current") { row(PickerMatch(current.item, null, null), true) }
  }
  item(key = "all-heading") { GroupLabel(stringResource(text.allHeading, list.total), topLevelListInset) }
  items(list.all, key = { "all-${options.key(it)}" }) { item ->
    row(PickerMatch(item, null, null), options.isCurrent(item))
  }
}

private fun <T> LazyListScope.searchRows(
  list: PickerList.Searching<T>,
  options: PickerOptions<T>,
  text: PickerText,
  row: @Composable (PickerMatch<T>, Boolean) -> Unit,
  onClear: () -> Unit,
) {
  if (list.matches.isEmpty()) {
    item(key = "no-match") { NoSearchMatch(stringResource(text.noMatch, list.query), onClear) }
    return
  }
  item(key = "count") {
    GroupLabel(stringResource(Res.string.picker_count, list.matches.size, list.total), topLevelListInset)
  }
  items(list.matches, key = { "match-${options.key(it.item)}" }) { match ->
    row(match, options.isCurrent(match.item))
  }
}
