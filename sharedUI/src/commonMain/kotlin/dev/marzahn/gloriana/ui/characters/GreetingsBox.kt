package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.characters.fields.LongTextField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.PoliteAnnouncement
import dev.marzahn.gloriana.ui.components.Segment
import dev.marzahn.gloriana.ui.components.SegmentCount
import dev.marzahn.gloriana.ui.components.SegmentWidth
import dev.marzahn.gloriana.ui.components.SegmentedControl
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_greeting
import dev.marzahn.gloriana.ui.resources.greetings_tab_alternate
import dev.marzahn.gloriana.ui.resources.greetings_tab_alternate_spoken
import dev.marzahn.gloriana.ui.resources.greetings_tab_first
import dev.marzahn.gloriana.ui.resources.greetings_tab_group
import dev.marzahn.gloriana.ui.resources.greetings_tab_group_spoken
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private class BoxNews(val text: String, val serial: Int)

@Composable
internal fun GreetingsBox(input: PanelInput, modifier: Modifier = Modifier) {
  GreetingsBox(input.copy, input.enabled, input::edit, input.editing.onAddGreeting, modifier)
}

@Composable
internal fun GreetingsBox(
  copy: CharacterCopy,
  enabled: Boolean,
  onEdit: (CharacterEdit) -> Unit,
  onAdd: (GreetingList) -> Int?,
  modifier: Modifier = Modifier,
) {
  val shown = rememberSaveable(saver = ShownGreetings.Saver) { ShownGreetings() }
  SideEffect { shown.settle(copy) }
  var said by remember { mutableStateOf<BoxNews?>(null) }
  var picking by remember { mutableStateOf<GreetingList?>(null) }
  val actions = BoxActions(
    enabled = enabled,
    onEdit = onEdit,
    onAdd = onAdd,
    onSay = { said = BoxNews(it, (said?.serial ?: 0) + 1) },
    onPick = { picking = it },
  )
  Column(modifier.fillMaxWidth()) {
    GreetingsTabs(copy, shown.tab, shown::select)
    when (val list = shown.tab.list) {
      null -> FirstGreeting(copy, actions)
      else -> ListedGreetings(ShownList(copy, list, shown.shownIn(copy, list), shown), actions)
    }
    PoliteAnnouncement(said?.text, event = said?.serial)
  }
  picking?.let { list ->
    GreetingsPickerDialog(
      list,
      copy.greetings(list),
      shown.shownIn(copy, list),
      onPick = {
        shown.show(list, it)
        picking = null
      },
      onDismiss = { picking = null },
    )
  }
}

@Composable
private fun GreetingsTabs(copy: CharacterCopy, tab: GreetingsTab, onSelect: (GreetingsTab) -> Unit) {
  val alternates = copy.greetings(GreetingList.Alternate).size
  val groups = copy.greetings(GreetingList.Group).size
  val segments = listOf(
    Segment(GreetingsTab.First, stringResource(Res.string.greetings_tab_first)),
    Segment(
      GreetingsTab.Alternate,
      stringResource(Res.string.greetings_tab_alternate),
      count = SegmentCount("$alternates", stringResource(Res.string.greetings_tab_alternate_spoken, alternates)),
    ),
    Segment(
      GreetingsTab.Group,
      stringResource(Res.string.greetings_tab_group),
      count = SegmentCount("$groups", stringResource(Res.string.greetings_tab_group_spoken, groups)),
    ),
  )
  SegmentedControl(segments, tab, onSelect, width = SegmentWidth.FillingWhereItFits)
}

@Composable
private fun FirstGreeting(copy: CharacterCopy, actions: BoxActions) {
  val label = stringResource(Res.string.field_greeting)
  LabelledField(label, Modifier.padding(top = GlorianaTheme.spacing.s10), optional = true) {
    LongTextField(
      label,
      copy.text(CharacterText.Greeting),
      { actions.onEdit(CharacterEdit.SetText(CharacterText.Greeting, it)) },
      enabled = actions.enabled,
    )
  }
}
