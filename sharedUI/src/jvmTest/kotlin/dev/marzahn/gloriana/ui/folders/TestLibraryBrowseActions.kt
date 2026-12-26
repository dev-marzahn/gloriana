package dev.marzahn.gloriana.ui.folders

import dev.marzahn.gloriana.ui.components.FilterChipPicker

fun <Sort> testLibraryBrowseActions(onRetrySearch: () -> Unit = {}): LibraryBrowseActions<Sort> = LibraryBrowseActions(
  header = LibraryHeaderActions(
    filterRow = FilterRowActions(tagsPicker = FilterChipPicker(open = false) {}),
  ),
  onRetrySearch = onRetrySearch,
)
