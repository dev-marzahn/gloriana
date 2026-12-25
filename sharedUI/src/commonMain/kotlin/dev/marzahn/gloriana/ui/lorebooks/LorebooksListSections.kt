package dev.marzahn.gloriana.ui.lorebooks

import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.ListedLorebook
import dev.marzahn.gloriana.logic.search.LorebookSort
import dev.marzahn.gloriana.ui.folders.LibraryFolderCopy
import dev.marzahn.gloriana.ui.folders.LibraryListSpec
import dev.marzahn.gloriana.ui.folders.NoMatchStrings
import dev.marzahn.gloriana.ui.folders.SearchCountStrings
import dev.marzahn.gloriana.ui.lists.LoadErrorCopy
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create_lorebook
import dev.marzahn.gloriana.ui.resources.filter_by_tags_lorebooks_help
import dev.marzahn.gloriana.ui.resources.filter_by_tags_show_lorebooks
import dev.marzahn.gloriana.ui.resources.folder_all_lorebooks
import dev.marzahn.gloriana.ui.resources.folder_at_top_lorebooks
import dev.marzahn.gloriana.ui.resources.folder_delete_lorebooks_part
import dev.marzahn.gloriana.ui.resources.folder_empty_lorebooks
import dev.marzahn.gloriana.ui.resources.folder_in_parent_lorebooks
import dev.marzahn.gloriana.ui.resources.lorebooks_error
import dev.marzahn.gloriana.ui.resources.lorebooks_error_detail
import dev.marzahn.gloriana.ui.resources.search_count_lorebooks
import dev.marzahn.gloriana.ui.resources.search_count_lorebooks_in_folder
import dev.marzahn.gloriana.ui.resources.search_count_lorebooks_in_folder_tree
import dev.marzahn.gloriana.ui.resources.search_lorebooks_placeholder
import dev.marzahn.gloriana.ui.resources.search_no_match_lorebooks_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_lorebooks_folder_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_lorebooks_folder_text
import dev.marzahn.gloriana.ui.resources.search_no_match_lorebooks_folder_text_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_lorebooks_text
import dev.marzahn.gloriana.ui.resources.search_no_match_lorebooks_text_filters
import dev.marzahn.gloriana.ui.resources.sort_last_chatted
import dev.marzahn.gloriana.ui.resources.sort_lorebooks
import dev.marzahn.gloriana.ui.resources.sort_name
import dev.marzahn.gloriana.ui.resources.sort_newest_first

internal val LorebooksFolderCopy = LibraryFolderCopy(
  allLabel = Res.string.folder_all_lorebooks,
  atTopSubtitle = Res.string.folder_at_top_lorebooks,
  inParentSubtitle = Res.string.folder_in_parent_lorebooks,
  deleteItemPlural = Res.plurals.folder_delete_lorebooks_part,
  emptyFolder = Res.string.folder_empty_lorebooks,
  tagsHelp = Res.string.filter_by_tags_lorebooks_help,
  tagsShowResult = Res.plurals.filter_by_tags_show_lorebooks,
  searchPlaceholder = Res.plurals.search_lorebooks_placeholder,
  sortHeader = Res.string.sort_lorebooks,
  searchCount = SearchCountStrings(
    all = Res.plurals.search_count_lorebooks,
    inFolder = Res.plurals.search_count_lorebooks_in_folder,
    inFolderTree = Res.plurals.search_count_lorebooks_in_folder_tree,
  ),
  noMatch = NoMatchStrings(
    folderTextFilters = Res.string.search_no_match_lorebooks_folder_text_filters,
    folderText = Res.string.search_no_match_lorebooks_folder_text,
    folderFilters = Res.string.search_no_match_lorebooks_folder_filters,
    textFilters = Res.string.search_no_match_lorebooks_text_filters,
    text = Res.string.search_no_match_lorebooks_text,
    filters = Res.string.search_no_match_lorebooks_filters,
  ),
)

internal val LorebooksListSpec = LibraryListSpec(
  kind = LibraryItemKind.Lorebook,
  copy = LorebooksFolderCopy,
  sortOptions = listOf(
    LorebookSort.NewestFirst to Res.string.sort_newest_first,
    LorebookSort.Name to Res.string.sort_name,
    LorebookSort.LastChatted to Res.string.sort_last_chatted,
  ),
  error = LoadErrorCopy(Res.string.lorebooks_error, Res.string.lorebooks_error_detail),
  createLabel = Res.string.create_lorebook,
  itemId = { listed: ListedLorebook -> listed.item.id },
)
