package dev.marzahn.gloriana.ui.lorebooks

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookPlaces
import dev.marzahn.gloriana.ui.components.joinedAsList
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.lorebook_entries
import dev.marzahn.gloriana.ui.resources.lorebook_entries_on
import dev.marzahn.gloriana.ui.resources.lorebook_entries_where
import dev.marzahn.gloriana.ui.resources.lorebook_entry_at_depth
import dev.marzahn.gloriana.ui.resources.lorebook_entry_place
import dev.marzahn.gloriana.ui.resources.lorebook_entry_unnamed
import dev.marzahn.gloriana.ui.resources.lorebook_not_attached
import dev.marzahn.gloriana.ui.resources.lorebook_position_after_character
import dev.marzahn.gloriana.ui.resources.lorebook_position_at_depth
import dev.marzahn.gloriana.ui.resources.lorebook_position_authors_note_bottom
import dev.marzahn.gloriana.ui.resources.lorebook_position_authors_note_top
import dev.marzahn.gloriana.ui.resources.lorebook_position_before_character
import dev.marzahn.gloriana.ui.resources.lorebook_position_examples_bottom
import dev.marzahn.gloriana.ui.resources.lorebook_position_examples_top
import dev.marzahn.gloriana.ui.resources.lorebook_position_outlet
import dev.marzahn.gloriana.ui.resources.lorebook_where_characters
import dev.marzahn.gloriana.ui.resources.lorebook_where_chats
import dev.marzahn.gloriana.ui.resources.lorebook_where_personas
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun entriesCount(entries: Int): String = pluralStringResource(Res.plurals.lorebook_entries, entries, entries)

@Composable
fun entriesOnLine(entries: Int, on: Int): String =
  pluralStringResource(Res.plurals.lorebook_entries_on, entries, entries, on)

@Composable
fun listedLine(entries: Int, global: Boolean, places: LorebookPlaces): String {
  val count = entriesCount(entries)
  return if (global) count else stringResource(Res.string.lorebook_entries_where, count, whereCounted(places))
}

@Composable
fun whereCounted(places: LorebookPlaces): String {
  if (places.isEmpty) return stringResource(Res.string.lorebook_not_attached)
  val characters = places.characters.size
  val personas = places.personas.size
  return joinedAsList(
    listOfNotNull(
      characters.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.lorebook_where_characters, it, it) },
      personas.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.lorebook_where_personas, it, it) },
      places.chats.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.lorebook_where_chats, it, it) },
    ),
  )
}

@Composable
fun whereNamed(places: LorebookPlaces): String {
  val chats = places.chats.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.lorebook_where_chats, it, it) }
  return joinedAsList(places.characters + places.personas + listOfNotNull(chats))
}

class EntryName(val text: String, val isPlaceholder: Boolean)

@Composable
fun entryName(fields: LorebookEntryFields): EntryName {
  val named = fields.comment.trim().ifEmpty { fields.keys.firstOrNull { it.isNotBlank() }?.trim().orEmpty() }
  return if (named.isEmpty()) {
    EntryName(stringResource(Res.string.lorebook_entry_unnamed), isPlaceholder = true)
  } else {
    EntryName(named, isPlaceholder = false)
  }
}

@Composable
fun entryPlaceLine(fields: LorebookEntryFields): String {
  val where = if (fields.position == EntryPosition.AtDepth) {
    stringResource(Res.string.lorebook_entry_at_depth, fields.depth)
  } else {
    stringResource(fields.position.label)
  }
  return stringResource(Res.string.lorebook_entry_place, where, fields.order)
}

val EntryPosition.label: StringResource
  get() = when (this) {
    EntryPosition.BeforeCharacter -> Res.string.lorebook_position_before_character
    EntryPosition.AfterCharacter -> Res.string.lorebook_position_after_character
    EntryPosition.AuthorsNoteTop -> Res.string.lorebook_position_authors_note_top
    EntryPosition.AuthorsNoteBottom -> Res.string.lorebook_position_authors_note_bottom
    EntryPosition.AtDepth -> Res.string.lorebook_position_at_depth
    EntryPosition.ExamplesTop -> Res.string.lorebook_position_examples_top
    EntryPosition.ExamplesBottom -> Res.string.lorebook_position_examples_bottom
    EntryPosition.Outlet -> Res.string.lorebook_position_outlet
  }
