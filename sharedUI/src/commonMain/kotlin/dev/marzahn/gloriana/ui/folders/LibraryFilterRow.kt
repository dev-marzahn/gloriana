package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaFilterChip
import dev.marzahn.gloriana.ui.components.GlorianaMenu
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.components.MenuItemTone
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.ScrollsFocusClearOfEdges
import dev.marzahn.gloriana.ui.components.TouchesReachIntoGaps
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.filter_clear
import dev.marzahn.gloriana.ui.resources.filter_favourites
import dev.marzahn.gloriana.ui.resources.filter_has_lorebook
import dev.marzahn.gloriana.ui.resources.filter_tags
import dev.marzahn.gloriana.ui.resources.filter_tags_count
import dev.marzahn.gloriana.ui.resources.ic_arrow_drop_down
import dev.marzahn.gloriana.ui.resources.ic_favorite
import dev.marzahn.gloriana.ui.resources.ic_favorite_filled
import dev.marzahn.gloriana.ui.resources.ic_filter_alt_off
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.resources.ic_menu_book_filled
import dev.marzahn.gloriana.ui.resources.ic_radio_button_checked
import dev.marzahn.gloriana.ui.resources.ic_radio_button_unchecked
import dev.marzahn.gloriana.ui.resources.ic_search
import dev.marzahn.gloriana.ui.resources.ic_sell
import dev.marzahn.gloriana.ui.resources.ic_sell_filled
import dev.marzahn.gloriana.ui.resources.ic_sort
import dev.marzahn.gloriana.ui.resources.search_everywhere
import dev.marzahn.gloriana.ui.resources.search_failed_detail
import dev.marzahn.gloriana.ui.resources.search_failed_headline
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

data class SortOption<T>(
  val value: T,
  val label: String,
)

class FilterRowState<S>(
  val sortHeader: String,
  val currentSort: S,
  val sortOptions: List<SortOption<S>>,
  val favouritesOnly: Boolean,
  val tagFilterCount: Int,
  val hasLorebook: Boolean? = null,
) {
  val hasAnyFilter: Boolean
    get() = favouritesOnly || tagFilterCount > 0 || hasLorebook == true
}

class FilterRowActions<S>(
  val onSort: (S) -> Unit = {},
  val onToggleFavourites: () -> Unit = {},
  val onOpenTags: () -> Unit = {},
  val onToggleHasLorebook: (() -> Unit)? = null,
  val onClearFilters: () -> Unit = {},
)

@Composable
fun <S> LibraryFilterRow(
  state: FilterRowState<S>,
  actions: FilterRowActions<S>,
  contentPadding: PaddingValues,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  ScrollsFocusClearOfEdges {
    TouchesReachIntoGaps(modifier.fillMaxWidth()) {
      Row(
        Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .height(IntrinsicSize.Min)
          .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
      ) {
        SortFilterChip(state.sortHeader, state.currentSort, state.sortOptions, actions.onSort)
        FilterChips(state, actions)
        if (state.hasAnyFilter) {
          ClearFiltersButton(actions.onClearFilters, Modifier.then(LeavesRowHeightToSiblings).fillMaxHeight())
        }
      }
    }
  }
}

@Composable
private fun FilterChips(state: FilterRowState<*>, actions: FilterRowActions<*>) {
  GlorianaFilterChip(
    label = stringResource(Res.string.filter_favourites),
    selected = state.favouritesOnly,
    onClick = actions.onToggleFavourites,
    leadingIcon = Res.drawable.ic_favorite,
    selectedLeadingIcon = Res.drawable.ic_favorite_filled,
  )
  val tagsActive = state.tagFilterCount > 0
  GlorianaFilterChip(
    label = if (tagsActive) {
      stringResource(Res.string.filter_tags_count, state.tagFilterCount)
    } else {
      stringResource(Res.string.filter_tags)
    },
    selected = tagsActive,
    onClick = actions.onOpenTags,
    leadingIcon = Res.drawable.ic_sell,
    selectedLeadingIcon = Res.drawable.ic_sell_filled,
    trailingIcon = Res.drawable.ic_arrow_drop_down,
    picker = true,
  )
  if (state.hasLorebook != null && actions.onToggleHasLorebook != null) {
    GlorianaFilterChip(
      label = stringResource(Res.string.filter_has_lorebook),
      selected = state.hasLorebook,
      onClick = actions.onToggleHasLorebook,
      leadingIcon = Res.drawable.ic_menu_book,
      selectedLeadingIcon = Res.drawable.ic_menu_book_filled,
    )
  }
}

private object LeavesRowHeightToSiblings : LayoutModifier {
  override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int = 0

  override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult =
    measurable.measure(constraints).run { layout(width, height) { placeRelative(0, 0) } }
}

@Composable
private fun ClearFiltersButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
  GlorianaButton(
    label = stringResource(Res.string.filter_clear),
    onClick = onClick,
    modifier = modifier,
    kind = ButtonKind.Ghost,
    icon = Res.drawable.ic_filter_alt_off,
  )
}

@Composable
private fun <S> SortFilterChip(
  sortHeader: String,
  currentSort: S,
  sortOptions: List<SortOption<S>>,
  onSort: (S) -> Unit,
) {
  var sortOpen by rememberSaveable { mutableStateOf(false) }
  val currentSortLabel = sortOptions.firstOrNull { it.value == currentSort }?.label.orEmpty()
  Box {
    GlorianaFilterChip(
      label = currentSortLabel,
      selected = false,
      onClick = { sortOpen = true },
      leadingIcon = Res.drawable.ic_sort,
      trailingIcon = Res.drawable.ic_arrow_drop_down,
      picker = true,
      expanded = sortOpen,
    )
    GlorianaMenu(
      expanded = sortOpen,
      onDismiss = { sortOpen = false },
      header = sortHeader,
      items = sortOptions.map { option ->
        val picked = option.value == currentSort
        MenuItem(
          label = option.label,
          icon = if (picked) Res.drawable.ic_radio_button_checked else Res.drawable.ic_radio_button_unchecked,
          onClick = { onSort(option.value) },
          tone = if (picked) MenuItemTone.Selected else MenuItemTone.Normal,
        )
      },
    )
  }
}

@Composable
fun SearchCountLine(text: String, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  Text(
    text = text,
    modifier = modifier.fillMaxWidth().padding(top = 4.dp, bottom = spacing.s6),
    style = GlorianaTheme.type.material.labelMedium,
    color = GlorianaTheme.colors.textSubtle,
  )
}

@Composable
fun SearchFailedNote(onRetry: () -> Unit, modifier: Modifier = Modifier) {
  RetryNote(
    headline = stringResource(Res.string.search_failed_headline),
    detail = Res.string.search_failed_detail,
    onRetry = onRetry,
    modifier = modifier,
  )
}

@Composable
fun SearchNoMatchBlock(
  message: String,
  hasFilters: Boolean,
  inFolder: Boolean,
  onClearFilters: () -> Unit,
  onSearchEverywhere: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  Column(
    modifier.fillMaxWidth().padding(vertical = spacing.s24, horizontal = spacing.s16),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    Text(
      text = message,
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.textMuted,
      textAlign = TextAlign.Center,
    )
    Row(
      horizontalArrangement = Arrangement.spacedBy(spacing.s8),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (hasFilters) ClearFiltersButton(onClearFilters)
      if (inFolder) {
        GlorianaButton(
          label = stringResource(Res.string.search_everywhere),
          onClick = onSearchEverywhere,
          kind = ButtonKind.Ghost,
          icon = Res.drawable.ic_search,
        )
      }
    }
  }
}
