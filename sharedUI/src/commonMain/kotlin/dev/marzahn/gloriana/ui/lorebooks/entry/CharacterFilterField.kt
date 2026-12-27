package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.characters.CharacterPicture
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.AddRowSize
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.highlighted
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.lorebooks.entryName
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerMatch
import dev.marzahn.gloriana.ui.picker.PickerOptions
import dev.marzahn.gloriana.ui.picker.PickerRowMinHeight
import dev.marzahn.gloriana.ui.picker.PickerText
import dev.marzahn.gloriana.ui.picker.SearchablePickerList
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.lorebook_entry_characters
import dev.marzahn.gloriana.ui.resources.lorebook_entry_characters_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_characters_unread
import dev.marzahn.gloriana.ui.resources.lorebook_entry_pick_character
import dev.marzahn.gloriana.ui.resources.lorebook_entry_pick_for
import dev.marzahn.gloriana.ui.resources.lorebook_entry_picked
import dev.marzahn.gloriana.ui.resources.lorebook_entry_picker_all
import dev.marzahn.gloriana.ui.resources.lorebook_entry_picker_empty
import dev.marzahn.gloriana.ui.resources.lorebook_entry_picker_no_match
import dev.marzahn.gloriana.ui.resources.lorebook_entry_picker_search
import dev.marzahn.gloriana.ui.resources.lorebook_entry_remove_character
import dev.marzahn.gloriana.ui.state.ListChange
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val AvatarSide = 40.dp
private const val LINE_SEPARATOR = " · "

private val PickText = PickerText(
  search = Res.plurals.lorebook_entry_picker_search,
  allHeading = Res.string.lorebook_entry_picker_all,
  noMatch = Res.string.lorebook_entry_picker_no_match,
)

private val FilterCharacters.list: List<FilterCharacter>
  get() = when (this) {
    is FilterCharacters.Read -> characters
    FilterCharacters.Reading, FilterCharacters.CouldNotRead -> emptyList()
  }

private val FilterCharacters.hint: StringResource
  get() = when (this) {
    FilterCharacters.Reading, is FilterCharacters.Read -> Res.string.lorebook_entry_characters_hint
    FilterCharacters.CouldNotRead -> Res.string.lorebook_entry_characters_unread
  }

@Composable
internal fun CharacterFilterField(input: EntryInput, characters: FilterCharacters) {
  var picking by rememberSaveable(input.entryId) { mutableStateOf(false) }
  val pickedIds = input.fields.characterFilter.characterIds
  val picked = pickedIds.mapNotNull { id -> characters.list.firstOrNull { it.id == id } }
  val changePicked = { change: ListChange<Uuid> -> input.edit { changingFilterCharacters(change) } }
  LabelledField(
    stringResource(Res.string.lorebook_entry_characters),
    hint = AnnotatedString(stringResource(characters.hint)),
    optional = true,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
      picked.forEach { character -> PickedRow(character) { changePicked { it - character.id } } }
      AddRow(
        stringResource(Res.string.lorebook_entry_pick_character),
        { picking = true },
        AddRowSize.S,
        enabled = characters is FilterCharacters.Read,
      )
    }
  }
  if (picking) {
    val entry = entryName(input.fields).text
    PickerDialog({ picking = false }) { frame ->
      CharacterPicker(characters.list, pickedIds.toSet(), entry, frame.exit, onExit = { picking = false }) { id ->
        changePicked { ids -> if (id in ids) ids else ids + id }
        picking = false
      }
    }
  }
}

@Composable
private fun FilterAvatar(character: FilterCharacter) {
  CharacterPicture(
    character.id,
    character.name,
    character.avatarPath,
    Modifier.size(AvatarSide).clip(GlorianaTheme.shapes.pill),
  )
}

@Composable
private fun PickedRow(character: FilterCharacter, onRemove: () -> Unit) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12),
  ) {
    FilterAvatar(character)
    Column(Modifier.weight(1f)) {
      Text(character.name, style = type.bodyLarge, color = colors.text)
      if (character.creator.isNotBlank()) {
        Text(character.creator, style = type.bodyMedium, color = colors.textMuted)
      }
    }
    GlorianaIconButton(
      Res.drawable.ic_close,
      stringResource(Res.string.lorebook_entry_remove_character, character.name),
      onRemove,
    )
  }
}

@Composable
private fun ColumnScope.CharacterPicker(
  characters: List<FilterCharacter>,
  picked: Set<Uuid>,
  entry: String,
  exit: PickerExit,
  onExit: () -> Unit,
  onPick: (Uuid) -> Unit,
) {
  PickerHeader(
    stringResource(Res.string.lorebook_entry_pick_character),
    exit,
    onExit,
    subtitle = stringResource(Res.string.lorebook_entry_pick_for, entry),
  )
  if (characters.isEmpty()) {
    Text(
      stringResource(Res.string.lorebook_entry_picker_empty),
      Modifier.padding(horizontal = GlorianaTheme.spacing.s24, vertical = GlorianaTheme.spacing.s16),
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.textMuted,
    )
    return
  }
  val options = PickerOptions(characters, FilterCharacter::id, FilterCharacter::name, line = { it.creator })
  SearchablePickerList(options, PickText) { match, _ ->
    PickerRow(match, picked = match.item.id in picked, onPick)
  }
}

@Composable
private fun PickerRow(match: PickerMatch<FilterCharacter>, picked: Boolean, onPick: (Uuid) -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val character = match.item
  val line = pickerLine(character.creator, match.inLine, picked)
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(GlorianaTheme.shapes.control, enabled = !picked) { onPick(character.id) }
      .heightIn(min = PickerRowMinHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    FilterAvatar(character)
    Column(Modifier.weight(1f)) {
      Text(
        highlighted(character.name, match.inName),
        style = type.titleMedium,
        color = colors.text.disabledUnless(!picked),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (line.isNotEmpty()) {
        Text(line, style = type.bodyMedium, color = colors.textMuted.disabledUnless(!picked), maxLines = 1)
      }
    }
    if (picked) Icon(painterResource(Res.drawable.ic_check_20), null, tint = colors.textMuted)
  }
}

@Composable
private fun pickerLine(creator: String, inCreator: IntRange?, picked: Boolean): AnnotatedString {
  val pickedText = stringResource(Res.string.lorebook_entry_picked)
  val creatorText = highlighted(creator, inCreator)
  return buildAnnotatedString {
    append(creatorText)
    if (picked) {
      if (creator.isNotBlank()) append(LINE_SEPARATOR)
      append(pickedText)
    }
  }
}
