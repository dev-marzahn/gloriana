package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_timer
import dev.marzahn.gloriana.ui.resources.lorebook_entry_cooldown
import dev.marzahn.gloriana.ui.resources.lorebook_entry_cooldown_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_delay
import dev.marzahn.gloriana.ui.resources.lorebook_entry_delay_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_msgs
import dev.marzahn.gloriana.ui.resources.lorebook_entry_off
import dev.marzahn.gloriana.ui.resources.lorebook_entry_sticky
import dev.marzahn.gloriana.ui.resources.lorebook_entry_sticky_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_timing
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TimingPanel(input: EntryInput) {
  val numbers = input.numbers
  Panel(
    Res.drawable.ic_timer,
    stringResource(Res.string.lorebook_entry_timing),
    listOf(
      { MessagesField(Res.string.lorebook_entry_sticky, Res.string.lorebook_entry_sticky_hint, numbers.sticky, input) },
      {
        MessagesField(
          Res.string.lorebook_entry_cooldown,
          Res.string.lorebook_entry_cooldown_hint,
          numbers.cooldown,
          input,
        )
      },
      { MessagesField(Res.string.lorebook_entry_delay, Res.string.lorebook_entry_delay_hint, numbers.delay, input) },
    ),
  )
}

@Composable
private fun MessagesField(label: StringResource, hint: StringResource, entry: NumberEntry<Int?>, input: EntryInput) {
  NumberField(
    NumberFieldText(
      stringResource(label),
      stringResource(hint),
      placeholder = stringResource(Res.string.lorebook_entry_off),
      suffix = stringResource(Res.string.lorebook_entry_msgs),
      optional = true,
    ),
    entry,
    input,
  )
}
