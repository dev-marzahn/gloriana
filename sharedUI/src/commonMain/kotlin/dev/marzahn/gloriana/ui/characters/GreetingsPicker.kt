package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.chats.Snippet
import dev.marzahn.gloriana.ui.chats.snippetAround
import dev.marzahn.gloriana.ui.components.highlighted
import dev.marzahn.gloriana.ui.picker.PickerCurrent
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerMatch
import dev.marzahn.gloriana.ui.picker.PickerOptions
import dev.marzahn.gloriana.ui.picker.PickerRowFrame
import dev.marzahn.gloriana.ui.picker.PickerText
import dev.marzahn.gloriana.ui.picker.SearchablePickerList
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.greeting_no_match
import dev.marzahn.gloriana.ui.resources.greeting_search
import dev.marzahn.gloriana.ui.resources.greetings_alternate_all
import dev.marzahn.gloriana.ui.resources.greetings_alternate_title
import dev.marzahn.gloriana.ui.resources.greetings_empty_greeting
import dev.marzahn.gloriana.ui.resources.greetings_group_all
import dev.marzahn.gloriana.ui.resources.greetings_group_title
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private val PickerRowHeight = 64.dp

private class NamedGreeting(val greeting: Greeting, val name: String)

@Composable
internal fun GreetingsPickerDialog(
  list: GreetingList,
  greetings: List<Greeting>,
  shown: Int?,
  onPick: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  val words = GreetingWords.of(list)
  val (title, allHeading) = when (list) {
    GreetingList.Alternate -> Res.string.greetings_alternate_title to Res.string.greetings_alternate_all
    GreetingList.Group -> Res.string.greetings_group_title to Res.string.greetings_group_all
  }
  val named = greetings.mapIndexed { index, greeting -> NamedGreeting(greeting, stringResource(words.name, index + 1)) }
  val options = PickerOptions(
    named,
    key = { it.greeting.key },
    name = { it.name },
    line = { it.greeting.text },
    current = PickerCurrent(heading = null) { it.greeting.key == shown },
  )
  val text = PickerText(Res.plurals.greeting_search, allHeading, Res.string.greeting_no_match)
  PickerDialog(onDismiss) { frame ->
    PickerHeader(stringResource(title), frame.exit, onDismiss)
    SearchablePickerList(options, text) { match, current ->
      GreetingRow(match, current) { onPick(match.item.greeting.key) }
    }
  }
}

@Composable
private fun GreetingRow(match: PickerMatch<NamedGreeting>, current: Boolean, onClick: () -> Unit) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  PickerRowFrame(current, PickerRowHeight, onClick) {
    Column(Modifier.weight(1f)) {
      Text(highlighted(match.item.name, match.inName), style = type.titleMedium, color = colors.text, maxLines = 1)
      val preview = previewOf(match.item.greeting.text, match.inLine)
      if (preview == null) {
        Text(stringResource(Res.string.greetings_empty_greeting), style = type.bodyMedium, color = colors.textSubtle)
      } else {
        Text(
          highlighted(preview.text, preview.match),
          style = type.bodyMedium,
          color = colors.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

private fun previewOf(text: String, match: IntRange?): Snippet? = when {
  text.isBlank() -> null
  match == null -> Snippet(text.lineSequence().first(String::isNotBlank).trim(), null)
  else -> snippetAround(text, match).let { Snippet(it.text.replace('\n', ' ').replace('\r', ' '), it.match) }
}
