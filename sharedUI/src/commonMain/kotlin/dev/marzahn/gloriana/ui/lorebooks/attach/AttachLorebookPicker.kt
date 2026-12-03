package dev.marzahn.gloriana.ui.lorebooks.attach

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.Mark
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.highlighted
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerMatch
import dev.marzahn.gloriana.ui.picker.PickerOptions
import dev.marzahn.gloriana.ui.picker.PickerText
import dev.marzahn.gloriana.ui.picker.SearchablePickerList
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.attach_a_lorebook
import dev.marzahn.gloriana.ui.resources.attach_entries_attached
import dev.marzahn.gloriana.ui.resources.attach_everywhere_mark
import dev.marzahn.gloriana.ui.resources.attach_picker_all
import dev.marzahn.gloriana.ui.resources.attach_picker_empty
import dev.marzahn.gloriana.ui.resources.attach_picker_no_match
import dev.marzahn.gloriana.ui.resources.attach_picker_search
import dev.marzahn.gloriana.ui.resources.attach_picker_to
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val PickerRowHeight = 64.dp

private val AttachText = PickerText(
  search = Res.plurals.attach_picker_search,
  allHeading = Res.string.attach_picker_all,
  noMatch = Res.string.attach_picker_no_match,
)

class AttachChoices(val lorebooks: List<LorebookItem>, val attached: Set<Uuid>, val subjectName: String)

@Composable
fun AttachLorebookDialog(choices: AttachChoices, onAttach: (Uuid) -> Unit, onDismiss: () -> Unit) {
  PickerDialog(onDismiss) { frame ->
    val attachAndClose = { lorebookId: Uuid ->
      onAttach(lorebookId)
      onDismiss()
    }
    AttachLorebookPicker(choices, frame.exit, attachAndClose, onDismiss)
  }
}

@Composable
fun ColumnScope.AttachLorebookPicker(
  choices: AttachChoices,
  exit: PickerExit,
  onAttach: (Uuid) -> Unit,
  onExit: () -> Unit,
) {
  PickerHeader(
    stringResource(Res.string.attach_a_lorebook),
    exit,
    onExit,
    subtitle = stringResource(Res.string.attach_picker_to, choices.subjectName),
  )
  if (choices.lorebooks.isEmpty()) {
    NoLorebooksYet()
    return
  }
  val options = PickerOptions(choices.lorebooks, LorebookItem::id, LorebookItem::name, line = { null })
  SearchablePickerList(options, AttachText) { match, _ ->
    AttachRow(match, attached = match.item.id in choices.attached, onAttach)
  }
}

@Composable
private fun NoLorebooksYet() {
  Text(
    stringResource(Res.string.attach_picker_empty),
    Modifier.padding(horizontal = GlorianaTheme.spacing.s24, vertical = GlorianaTheme.spacing.s16),
    style = GlorianaTheme.type.material.bodyMedium,
    color = GlorianaTheme.colors.textMuted,
  )
}

@Composable
private fun AttachRow(match: PickerMatch<LorebookItem>, attached: Boolean, onAttach: (Uuid) -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val lorebook = match.item
  val entries = entriesText(lorebook.entryCount)
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(GlorianaTheme.shapes.control, enabled = !attached) { onAttach(lorebook.id) }
      .then(if (attached) Modifier.semantics { disabled() } else Modifier)
      .heightIn(min = PickerRowHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    RowTile(Res.drawable.ic_menu_book, ListDensity.Screen)
    Column(Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s6)) {
        Text(
          highlighted(lorebook.name, match.inName),
          Modifier.weight(1f, fill = false),
          style = type.titleMedium,
          color = colors.text.disabledUnless(!attached),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (lorebook.global) Mark(stringResource(Res.string.attach_everywhere_mark))
      }
      Text(
        if (attached) stringResource(Res.string.attach_entries_attached, entries) else entries,
        style = type.bodyMedium,
        color = colors.textMuted.disabledUnless(!attached),
        maxLines = 1,
      )
    }
    if (attached) Icon(painterResource(Res.drawable.ic_check_20), null, tint = colors.textMuted)
  }
}
