package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.highlightedMatch
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerSearchField
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.filter_by_tags_all_header
import dev.marzahn.gloriana.ui.resources.filter_by_tags_clear
import dev.marzahn.gloriana.ui.resources.filter_by_tags_no_match
import dev.marzahn.gloriana.ui.resources.filter_by_tags_search_placeholder
import dev.marzahn.gloriana.ui.resources.filter_by_tags_set_header
import dev.marzahn.gloriana.ui.resources.filter_by_tags_state_excluded
import dev.marzahn.gloriana.ui.resources.filter_by_tags_state_included
import dev.marzahn.gloriana.ui.resources.filter_by_tags_state_not_used
import dev.marzahn.gloriana.ui.resources.filter_by_tags_title
import dev.marzahn.gloriana.ui.resources.filter_by_tags_with
import dev.marzahn.gloriana.ui.resources.filter_by_tags_without
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_check_box_filled
import dev.marzahn.gloriana.ui.resources.ic_check_box_outline_blank
import dev.marzahn.gloriana.ui.resources.ic_disabled_by_default_filled
import dev.marzahn.gloriana.ui.resources.search_clear
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private enum class TagFilterMode { NotUsed, With, Without }

@Composable
fun FilterByTagsPicker(
  tags: List<TagWithCount>,
  includeIds: Set<Uuid>,
  excludeIds: Set<Uuid>,
  helpText: String,
  showResultLabel: String,
  onCycleTag: (Uuid) -> Unit,
  onClear: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var query by rememberSaveable { mutableStateOf("") }
  val initialSetIds = remember { includeIds + excludeIds }
  val filtered = remember(tags, query) {
    val needle = query.trim()
    val sorted = tags.sortedWith(compareBy({ it.tag.name.lowercase() }, { it.tag.name }))
    if (needle.isEmpty()) sorted else sorted.filter { it.tag.name.contains(needle, ignoreCase = true) }
  }
  val setRows = remember(filtered, initialSetIds) { filtered.filter { it.tag.id in initialSetIds } }
  val otherRows = remember(filtered, initialSetIds) { filtered.filter { it.tag.id !in initialSetIds } }

  PickerDialog(onDismiss = onDismiss) { frame ->
    Column(modifier.fillMaxWidth().weight(1f)) {
      FilterByTagsHeader(frame.exit, includeIds.isNotEmpty() || excludeIds.isNotEmpty(), onClear, onDismiss)
      Text(
        text = helpText,
        modifier = Modifier.padding(horizontal = GlorianaTheme.spacing.s16),
        style = GlorianaTheme.type.material.bodyMedium,
        color = GlorianaTheme.colors.textMuted,
      )
      PickerSearchField(
        query = query,
        onQueryChange = { query = it },
        placeholder = pluralStringResource(Res.plurals.filter_by_tags_search_placeholder, tags.size, tags.size),
      )
      FilterByTagsList(
        setRows = setRows,
        otherRows = otherRows,
        includeIds = includeIds,
        excludeIds = excludeIds,
        query = query,
        onCycleTag = onCycleTag,
        onClearQuery = { query = "" },
        modifier = Modifier.weight(1f).fillMaxWidth(),
      )
    }
    HorizontalDivider(color = GlorianaTheme.colors.borderSubtle)
    Box(Modifier.fillMaxWidth().padding(GlorianaTheme.spacing.s16)) {
      GlorianaButton(
        label = showResultLabel,
        onClick = onDismiss,
        kind = ButtonKind.Primary,
        icon = Res.drawable.ic_check_20,
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

@Composable
private fun FilterByTagsHeader(
  exit: PickerExit,
  hasSelection: Boolean,
  onClear: () -> Unit,
  onDismiss: () -> Unit,
) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    PickerHeader(
      title = stringResource(Res.string.filter_by_tags_title),
      exit = exit,
      onExit = onDismiss,
      modifier = Modifier.weight(1f),
    )
    if (hasSelection) {
      GlorianaButton(
        label = stringResource(Res.string.filter_by_tags_clear),
        onClick = onClear,
        kind = ButtonKind.Ghost,
        modifier = Modifier.padding(end = GlorianaTheme.spacing.s8),
      )
    }
  }
}

@Composable
private fun FilterByTagsList(
  setRows: List<TagWithCount>,
  otherRows: List<TagWithCount>,
  includeIds: Set<Uuid>,
  excludeIds: Set<Uuid>,
  query: String,
  onCycleTag: (Uuid) -> Unit,
  onClearQuery: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(modifier) {
    if (setRows.isEmpty() && otherRows.isEmpty() && query.isNotBlank()) {
      item(key = "no-match") {
        TagNoMatch(query.trim(), onClearQuery)
      }
    } else {
      if (setRows.isNotEmpty()) {
        item(key = "set-header") { SectionLabel(stringResource(Res.string.filter_by_tags_set_header, setRows.size)) }
        items(setRows, key = { "set-${it.tag.id}" }) { item ->
          TagFilterRow(item, modeOf(item.tag.id, includeIds, excludeIds), query) { onCycleTag(item.tag.id) }
        }
      }
      if (otherRows.isNotEmpty()) {
        item(key = "all-header") { SectionLabel(stringResource(Res.string.filter_by_tags_all_header, otherRows.size)) }
        items(otherRows, key = { "all-${it.tag.id}" }) { item ->
          TagFilterRow(item, modeOf(item.tag.id, includeIds, excludeIds), query) { onCycleTag(item.tag.id) }
        }
      }
    }
  }
}

@Composable
private fun TagNoMatch(query: String, onClearQuery: () -> Unit) {
  Column(
    Modifier.fillMaxWidth().padding(GlorianaTheme.spacing.s24),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    Text(
      stringResource(Res.string.filter_by_tags_no_match, query),
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.textMuted,
    )
    GlorianaButton(label = stringResource(Res.string.search_clear), onClick = onClearQuery, kind = ButtonKind.Ghost)
  }
}

private fun modeOf(id: Uuid, includeIds: Set<Uuid>, excludeIds: Set<Uuid>): TagFilterMode = when (id) {
  in includeIds -> TagFilterMode.With
  in excludeIds -> TagFilterMode.Without
  else -> TagFilterMode.NotUsed
}

@Composable
private fun SectionLabel(text: String) {
  val spacing = GlorianaTheme.spacing
  Text(
    text = text,
    modifier = Modifier.padding(horizontal = spacing.s16, vertical = spacing.s8),
    style = GlorianaTheme.type.material.labelMedium,
    color = GlorianaTheme.colors.textSubtle,
  )
}

@Composable
private fun TagFilterRow(
  item: TagWithCount,
  mode: TagFilterMode,
  query: String,
  onClick: () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val icon = when (mode) {
    TagFilterMode.NotUsed -> Res.drawable.ic_check_box_outline_blank
    TagFilterMode.With -> Res.drawable.ic_check_box_filled
    TagFilterMode.Without -> Res.drawable.ic_disabled_by_default_filled
  }
  val iconTint = if (mode == TagFilterMode.NotUsed) colors.textMuted else colors.accentText
  val stateText = when (mode) {
    TagFilterMode.NotUsed -> stringResource(Res.string.filter_by_tags_state_not_used)
    TagFilterMode.With -> stringResource(Res.string.filter_by_tags_state_included)
    TagFilterMode.Without -> stringResource(Res.string.filter_by_tags_state_excluded)
  }
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .clickable(
        role = Role.Checkbox,
        indication = GlorianaIndication(GlorianaTheme.shapes.control),
        interactionSource = null,
        onClick = onClick,
      )
      .semantics(mergeDescendants = true) { stateDescription = stateText }
      .padding(horizontal = spacing.s16, vertical = spacing.s12),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp), tint = iconTint)
    Text(
      text = highlightedMatch(item.tag.name, query, colors.accentText),
      modifier = Modifier.weight(1f),
      style = type.bodyLarge,
      color = colors.text,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (mode != TagFilterMode.NotUsed) {
      val badge = if (mode == TagFilterMode.With) {
        stringResource(Res.string.filter_by_tags_with)
      } else {
        stringResource(Res.string.filter_by_tags_without)
      }
      Text(text = badge, style = type.labelMedium, color = colors.accentText)
    }
    Text(text = item.count.toString(), style = type.bodySmall, color = colors.textSubtle)
  }
}
