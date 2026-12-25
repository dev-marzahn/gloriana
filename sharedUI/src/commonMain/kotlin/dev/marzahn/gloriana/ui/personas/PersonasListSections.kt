package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.ui.folders.LibraryFolderCopy
import dev.marzahn.gloriana.ui.folders.LibraryListSpec
import dev.marzahn.gloriana.ui.folders.NoMatchStrings
import dev.marzahn.gloriana.ui.folders.SearchCountStrings
import dev.marzahn.gloriana.ui.lists.LoadErrorCopy
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create_persona
import dev.marzahn.gloriana.ui.resources.filter_by_tags_personas_help
import dev.marzahn.gloriana.ui.resources.filter_by_tags_show_personas
import dev.marzahn.gloriana.ui.resources.folder_all_personas
import dev.marzahn.gloriana.ui.resources.folder_at_top_personas
import dev.marzahn.gloriana.ui.resources.folder_delete_personas_part
import dev.marzahn.gloriana.ui.resources.folder_empty_personas
import dev.marzahn.gloriana.ui.resources.folder_in_parent_personas
import dev.marzahn.gloriana.ui.resources.personas_error
import dev.marzahn.gloriana.ui.resources.personas_error_detail
import dev.marzahn.gloriana.ui.resources.search_count_personas
import dev.marzahn.gloriana.ui.resources.search_count_personas_in_folder
import dev.marzahn.gloriana.ui.resources.search_count_personas_in_folder_tree
import dev.marzahn.gloriana.ui.resources.search_no_match_personas_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_personas_folder_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_personas_folder_text
import dev.marzahn.gloriana.ui.resources.search_no_match_personas_folder_text_filters
import dev.marzahn.gloriana.ui.resources.search_no_match_personas_text
import dev.marzahn.gloriana.ui.resources.search_no_match_personas_text_filters
import dev.marzahn.gloriana.ui.resources.search_personas_placeholder
import dev.marzahn.gloriana.ui.resources.sort_last_chatted
import dev.marzahn.gloriana.ui.resources.sort_name
import dev.marzahn.gloriana.ui.resources.sort_newest_first
import dev.marzahn.gloriana.ui.resources.sort_personas
import dev.marzahn.gloriana.ui.resources.sort_your_order

internal val PersonasFolderCopy = LibraryFolderCopy(
  allLabel = Res.string.folder_all_personas,
  atTopSubtitle = Res.string.folder_at_top_personas,
  inParentSubtitle = Res.string.folder_in_parent_personas,
  deleteItemPlural = Res.plurals.folder_delete_personas_part,
  emptyFolder = Res.string.folder_empty_personas,
  tagsHelp = Res.string.filter_by_tags_personas_help,
  tagsShowResult = Res.plurals.filter_by_tags_show_personas,
  searchPlaceholder = Res.plurals.search_personas_placeholder,
  sortHeader = Res.string.sort_personas,
  searchCount = SearchCountStrings(
    all = Res.plurals.search_count_personas,
    inFolder = Res.plurals.search_count_personas_in_folder,
    inFolderTree = Res.plurals.search_count_personas_in_folder_tree,
  ),
  noMatch = NoMatchStrings(
    folderTextFilters = Res.string.search_no_match_personas_folder_text_filters,
    folderText = Res.string.search_no_match_personas_folder_text,
    folderFilters = Res.string.search_no_match_personas_folder_filters,
    textFilters = Res.string.search_no_match_personas_text_filters,
    text = Res.string.search_no_match_personas_text,
    filters = Res.string.search_no_match_personas_filters,
  ),
)

internal val PersonasListSpec = LibraryListSpec(
  kind = LibraryItemKind.Persona,
  copy = PersonasFolderCopy,
  sortOptions = listOf(
    PersonaSort.YourOrder to Res.string.sort_your_order,
    PersonaSort.NewestFirst to Res.string.sort_newest_first,
    PersonaSort.Name to Res.string.sort_name,
    PersonaSort.LastChatted to Res.string.sort_last_chatted,
  ),
  error = LoadErrorCopy(Res.string.personas_error, Res.string.personas_error_detail),
  createLabel = Res.string.create_persona,
  itemId = PersonaItem::id,
)
