package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.chat.Greeting
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.NoSearchMatch
import dev.marzahn.gloriana.ui.components.highlighted
import dev.marzahn.gloriana.ui.components.rangeOf
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.lists.topLevelListInset
import dev.marzahn.gloriana.ui.navigation.ShellInsets
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerSearchField
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.greeting_no_match
import dev.marzahn.gloriana.ui.resources.greeting_picker_hint
import dev.marzahn.gloriana.ui.resources.greeting_picker_subtitle
import dev.marzahn.gloriana.ui.resources.greeting_search
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.picker_count
import dev.marzahn.gloriana.ui.resources.picker_picked
import dev.marzahn.gloriana.ui.resources.start_chat_greeting
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val GreetingRowHeight = 72.dp
private val CheckSize = 16.dp
private val ChevronSize = 20.dp
private const val GREETING_LINES = 2

private class GreetingMatch(val position: Int, val match: IntRange?)

@Composable
fun GreetingPickerDialog(
  character: StartCharacter,
  picked: Greeting,
  onPick: (Greeting) -> Unit,
  onDismiss: () -> Unit,
  safeArea: WindowInsets = ShellInsets.safeArea,
  onCopyLink: () -> Unit = {},
) {
  var reading by rememberSaveable { mutableStateOf<Int?>(null) }
  PickerDialog(onDismiss, safeArea) { frame ->
    when (val position = reading) {
      null -> GreetingList(character, picked.position, frame.exit, onOpen = { reading = it }, onExit = onDismiss)
      else -> GreetingReader(
        character.greetings,
        position,
        onUse = { onPick(greetingAt(it)) },
        onBack = { reading = null },
        onCopyLink = onCopyLink,
      )
    }
  }
}

@Composable
private fun ColumnScope.GreetingList(
  character: StartCharacter,
  pickedPosition: Int,
  exit: PickerExit,
  onOpen: (Int) -> Unit,
  onExit: () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val count = character.greetings.size
  var query by rememberSaveable { mutableStateOf("") }
  PickerHeader(
    stringResource(Res.string.start_chat_greeting),
    exit,
    onExit,
    subtitle = pluralStringResource(Res.plurals.greeting_picker_subtitle, count, character.name, count),
  )
  PickerSearchField(query, { query = it }, pluralStringResource(Res.plurals.greeting_search, count, count))
  Text(
    stringResource(Res.string.greeting_picker_hint),
    Modifier.padding(horizontal = GlorianaTheme.gutter).padding(bottom = spacing.s8),
    style = GlorianaTheme.type.material.bodySmall,
    color = colors.textSubtle,
  )
  val needle = query.trim()
  val matches = character.greetings.mapIndexedNotNull { position, text ->
    if (needle.isEmpty()) return@mapIndexedNotNull GreetingMatch(position, null)
    text.rangeOf(needle)?.let { GreetingMatch(position, it) }
  }
  LazyColumn(
    Modifier.weight(1f).fillMaxWidth(),
    contentPadding = PaddingValues(start = spacing.s8, end = spacing.s8, bottom = spacing.s16),
  ) {
    if (needle.isNotEmpty() && matches.isEmpty()) {
      item(key = "no-match") { NoSearchMatch(stringResource(Res.string.greeting_no_match, needle), { query = "" }) }
    }
    if (needle.isNotEmpty() && matches.isNotEmpty()) {
      item(key = "count") {
        GroupLabel(stringResource(Res.string.picker_count, matches.size, count), topLevelListInset)
      }
    }
    items(matches, key = { it.position }) { match ->
      GreetingRow(character.greetings[match.position], match, match.position == pickedPosition, onOpen)
    }
  }
}

@Composable
private fun GreetingRow(text: String, match: GreetingMatch, picked: Boolean, onOpen: (Int) -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val snippet = snippetAround(text, match.match)
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(GlorianaTheme.shapes.control) { onOpen(match.position) }
      .heightIn(min = GreetingRowHeight)
      .padding(horizontal = GlorianaTheme.gutter - spacing.s8, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s6)) {
        Text(greetingName(greetingAt(match.position)), style = type.titleMedium, color = colors.text)
        if (picked) {
          Icon(painterResource(Res.drawable.ic_check_20), null, Modifier.size(CheckSize), tint = colors.accentText)
          Text(stringResource(Res.string.picker_picked), style = type.labelMedium, color = colors.accentText)
        }
      }
      Text(
        highlighted(snippet.text, snippet.match),
        style = GlorianaTheme.type.readingSmall,
        color = colors.textMuted,
        maxLines = GREETING_LINES,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Icon(painterResource(Res.drawable.ic_chevron_right), null, Modifier.size(ChevronSize), tint = colors.textSubtle)
  }
}
