package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.AvatarSize
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.FilterChipClear
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaFilterChip
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.SearchField
import dev.marzahn.gloriana.ui.components.highlighted
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.folders.SearchCountLine
import dev.marzahn.gloriana.ui.lists.drawnBoxInset
import dev.marzahn.gloriana.ui.picker.PickerCurrent
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerOptions
import dev.marzahn.gloriana.ui.picker.PickerText
import dev.marzahn.gloriana.ui.picker.SearchablePickerList
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chats_filter_all_characters
import dev.marzahn.gloriana.ui.resources.chats_filter_any_character
import dev.marzahn.gloriana.ui.resources.chats_filter_by_character
import dev.marzahn.gloriana.ui.resources.chats_filter_chat_count
import dev.marzahn.gloriana.ui.resources.chats_filter_clear_character
import dev.marzahn.gloriana.ui.resources.chats_filter_no_character_match
import dev.marzahn.gloriana.ui.resources.chats_filter_search_characters
import dev.marzahn.gloriana.ui.resources.chats_search_count
import dev.marzahn.gloriana.ui.resources.chats_search_count_with
import dev.marzahn.gloriana.ui.resources.chats_search_no_match
import dev.marzahn.gloriana.ui.resources.chats_search_no_match_character
import dev.marzahn.gloriana.ui.resources.chats_search_no_match_with
import dev.marzahn.gloriana.ui.resources.chats_search_placeholder
import dev.marzahn.gloriana.ui.resources.ic_arrow_drop_down
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.resources.search_searching
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private const val SLOW_SEARCH_MS = 300L
private val FilterRowMinHeight = 60.dp

private val CharacterFilterPickerText = PickerText(
  search = Res.plurals.chats_filter_search_characters,
  allHeading = Res.string.chats_filter_all_characters,
  noMatch = Res.string.chats_filter_no_character_match,
)

private sealed interface CharacterFilterOption {
  data object Any : CharacterFilterOption

  data class Of(val character: ChatFilterCharacter) : CharacterFilterOption
}

@Composable
internal fun ChatSearchHeader(
  state: ChatsState.Loaded,
  density: ListDensity,
  actions: ChatsActions,
  searchFocus: FocusRequester,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val inset = drawnBoxInset(density)
  Column(
    modifier.fillMaxWidth().padding(horizontal = inset, vertical = spacing.s6),
    verticalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    SearchField(
      query = state.searchText,
      onQueryChange = actions.onSearchChange,
      placeholder = pluralStringResource(Res.plurals.chats_search_placeholder, state.totalChats, state.totalChats),
      modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
      density = density,
      onEscapeWhenEmpty = { (state.filterCharacter != null).also { if (it) actions.onSelectCharacter(null) } },
    )
    CharacterFilterChip(
      selected = state.filterCharacter,
      onOpen = actions.onOpenCharacterFilter,
      onClear = { actions.onSelectCharacter(null) },
    )
  }
}

@Composable
private fun CharacterFilterChip(
  selected: ChatFilterCharacter?,
  onOpen: () -> Unit,
  onClear: () -> Unit,
) {
  val clearDescription = stringResource(Res.string.chats_filter_clear_character)
  GlorianaFilterChip(
    label = selected?.name ?: stringResource(Res.string.chats_filter_any_character),
    selected = selected != null,
    onClick = onOpen,
    leadingIcon = Res.drawable.ic_person,
    trailingIcon = Res.drawable.ic_arrow_drop_down.takeIf { selected == null },
    clear = if (selected != null) FilterChipClear(clearDescription, onClear) else null,
  )
}

@Composable
internal fun ChatSearchCountBanner(
  state: ChatsState.Loaded,
  density: ListDensity,
) {
  var showSlow by remember { mutableStateOf(false) }
  LaunchedEffect(state.searching) {
    if (state.searching) {
      delay(SLOW_SEARCH_MS)
      showSlow = true
    } else {
      showSlow = false
    }
  }
  val text = when {
    showSlow -> stringResource(Res.string.search_searching)
    state.filterCharacter != null -> stringResource(
      Res.string.chats_search_count_with,
      state.rows.size,
      state.totalChats,
      state.filterCharacter.name,
    )
    else -> stringResource(Res.string.chats_search_count, state.rows.size, state.totalChats)
  }
  SearchCountLine(text, Modifier.padding(horizontal = drawnBoxInset(density)))
}

@Composable
internal fun ChatSearchNoMatch(
  reason: ChatNoMatchReason,
  density: ListDensity,
  onClearCharacter: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  val message = when (reason) {
    is ChatNoMatchReason.WithCharacterAndQuery ->
      stringResource(Res.string.chats_search_no_match_with, reason.character.name, reason.query)
    is ChatNoMatchReason.QueryOnly -> stringResource(Res.string.chats_search_no_match, reason.query)
    is ChatNoMatchReason.CharacterOnly ->
      stringResource(Res.string.chats_search_no_match_character, reason.character.name)
  }
  val hasCharacter = reason !is ChatNoMatchReason.QueryOnly
  Column(
    modifier
      .fillMaxWidth()
      .padding(horizontal = drawnBoxInset(density), vertical = spacing.s24),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Text(
      text = message,
      style = GlorianaTheme.type.material.bodyMedium,
      color = GlorianaTheme.colors.textMuted,
      textAlign = TextAlign.Center,
    )
    if (hasCharacter) {
      GlorianaButton(
        label = stringResource(Res.string.chats_filter_any_character),
        onClick = onClearCharacter,
        kind = ButtonKind.Ghost,
        icon = Res.drawable.ic_person,
      )
    }
  }
}

@Composable
internal fun ChatCharacterFilterPicker(
  characters: List<ChatFilterCharacter>,
  selectedId: Uuid?,
  onSelect: (Uuid?) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val anyLabel = stringResource(Res.string.chats_filter_any_character)
  val options = remember(characters, selectedId, anyLabel) {
    PickerOptions<CharacterFilterOption>(
      items = characters.map(CharacterFilterOption::Of),
      key = { option ->
        when (option) {
          CharacterFilterOption.Any -> "any"
          is CharacterFilterOption.Of -> option.character.id.toString()
        }
      },
      name = { option ->
        when (option) {
          CharacterFilterOption.Any -> anyLabel
          is CharacterFilterOption.Of -> option.character.name
        }
      },
      line = { null },
      current = PickerCurrent(heading = null) { option ->
        when (option) {
          CharacterFilterOption.Any -> selectedId == null
          is CharacterFilterOption.Of -> option.character.id == selectedId
        }
      },
      leading = CharacterFilterOption.Any,
    )
  }
  PickerDialog(onDismiss = onDismiss) { frame ->
    Column(modifier.fillMaxWidth().weight(1f)) {
      PickerHeader(
        title = stringResource(Res.string.chats_filter_by_character),
        exit = frame.exit,
        onExit = onDismiss,
      )
      SearchablePickerList(options, CharacterFilterPickerText) { match, current ->
        when (val option = match.item) {
          CharacterFilterOption.Any -> AnyCharacterPickerRow(current = current) {
            onSelect(null)
            onDismiss()
          }
          is CharacterFilterOption.Of -> CharacterFilterPickerRow(
            character = option.character,
            match = match.inName,
            current = current,
            onClick = {
              onSelect(option.character.id)
              onDismiss()
            },
          )
        }
      }
    }
  }
}

@Composable
private fun AnyCharacterPickerRow(current: Boolean, onClick: () -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(shape, onClick = onClick)
      .background(if (current) colors.accentSoft else Color.Transparent, shape)
      .border(1.dp, if (current) colors.accentRing else Color.Transparent, shape)
      .heightIn(min = FilterRowMinHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    RowTile(Res.drawable.ic_person, ListDensity.Screen)
    Text(
      text = stringResource(Res.string.chats_filter_any_character),
      modifier = Modifier.weight(1f),
      style = GlorianaTheme.type.material.titleMedium,
      color = colors.text,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (current) {
      Icon(painterResource(Res.drawable.ic_check_20), null, tint = colors.accentText)
    }
  }
}

@Composable
private fun CharacterFilterPickerRow(
  character: ChatFilterCharacter,
  match: IntRange?,
  current: Boolean,
  onClick: () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(shape, onClick = onClick)
      .background(if (current) colors.accentSoft else Color.Transparent, shape)
      .border(1.dp, if (current) colors.accentRing else Color.Transparent, shape)
      .heightIn(min = FilterRowMinHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    ChatAvatar(
      picture = ChatRowPicture.Of(character.id, character.name, character.avatarPath),
      side = AvatarSize.List.side,
    )
    Column(Modifier.weight(1f)) {
      Text(
        text = highlighted(character.name, match),
        style = GlorianaTheme.type.material.titleMedium,
        color = colors.text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = pluralStringResource(Res.plurals.chats_filter_chat_count, character.chatCount, character.chatCount),
        style = GlorianaTheme.type.material.bodyMedium,
        color = colors.textMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (current) {
      Icon(painterResource(Res.drawable.ic_check_20), null, tint = colors.accentText)
    }
  }
}
