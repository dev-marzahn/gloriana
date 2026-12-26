package dev.marzahn.gloriana.ui.lorebooks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.GlorianaSwitch
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.KnownTags
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.PanelHeading
import dev.marzahn.gloriana.ui.components.RowDivider
import dev.marzahn.gloriana.ui.components.SettingRow
import dev.marzahn.gloriana.ui.components.TagsField
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.field_tags
import dev.marzahn.gloriana.ui.resources.ic_format_list_numbered
import dev.marzahn.gloriana.ui.resources.ic_push_pin
import dev.marzahn.gloriana.ui.resources.ic_sort
import dev.marzahn.gloriana.ui.resources.ic_tune
import dev.marzahn.gloriana.ui.resources.lorebook_active_everywhere
import dev.marzahn.gloriana.ui.resources.lorebook_active_everywhere_hint
import dev.marzahn.gloriana.ui.resources.lorebook_add_entry
import dev.marzahn.gloriana.ui.resources.lorebook_attached_to
import dev.marzahn.gloriana.ui.resources.lorebook_attached_to_hint
import dev.marzahn.gloriana.ui.resources.lorebook_attached_to_nothing
import dev.marzahn.gloriana.ui.resources.lorebook_entries_panel
import dev.marzahn.gloriana.ui.resources.lorebook_entries_sorted
import dev.marzahn.gloriana.ui.resources.lorebook_entry_always
import dev.marzahn.gloriana.ui.resources.lorebook_entry_on_for
import dev.marzahn.gloriana.ui.resources.lorebook_no_entries
import dev.marzahn.gloriana.ui.resources.lorebook_no_name
import dev.marzahn.gloriana.ui.resources.lorebook_panel
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val LineIconSize = 16.dp

private val entryRowHeight: Dp
  @Composable @ReadOnlyComposable get() = if (GlorianaTheme.widthClass.pointerDense) 56.dp else 72.dp

class LorebookEditing(
  val nameFocus: FocusRequester,
  val onIntent: (LorebookIntent) -> Unit,
  val onOpenEntry: (Uuid) -> Unit,
  val onAddEntry: () -> Unit,
  val knownTags: KnownTags = KnownTags.Loading,
)

@Composable
internal fun LorebookPanels(page: LorebookPageState.Shown, editing: LorebookEditing) {
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s24)) {
    LorebookPanel(page, editing)
    EntriesPanel(page, editing)
  }
}

@Composable
private fun LorebookPanel(page: LorebookPageState.Shown, editing: LorebookEditing) {
  val lorebook = page.draft
  val enabled = !page.session.isSaving
  val onIntent = editing.onIntent
  val nameRow: @Composable () -> Unit = {
    NameField(lorebook.name, page.session.nameMissing, enabled, editing)
  }
  val tagsRow: @Composable () -> Unit = {
    TagsField(
      label = stringResource(Res.string.field_tags),
      tags = page.tags,
      knownTags = editing.knownTags,
      onChange = { onIntent(LorebookIntent.ChangeTags(it)) },
      enabled = enabled,
    )
  }
  val everywhereRow: @Composable () -> Unit = {
    SettingRow(
      stringResource(Res.string.lorebook_active_everywhere),
      AnnotatedString(stringResource(Res.string.lorebook_active_everywhere_hint)),
      error = null,
      enabled = enabled,
    ) {
      GlorianaSwitch(
        lorebook.global,
        { onIntent(LorebookIntent.Edit(LorebookEdit.SetGlobal(it))) },
        enabled = enabled,
      )
    }
  }
  val attachedRow: @Composable () -> Unit = { AttachedToRow(page) }
  Panel(
    Res.drawable.ic_tune,
    stringResource(Res.string.lorebook_panel),
    if (page.stored == null) {
      listOf(nameRow, tagsRow, everywhereRow)
    } else {
      listOf(nameRow, tagsRow, everywhereRow, attachedRow)
    },
  )
}

@Composable
private fun NameField(name: String, missing: Boolean, enabled: Boolean, editing: LorebookEditing) {
  val error = if (missing) stringResource(Res.string.lorebook_no_name) else null
  LabelledField(stringResource(Res.string.field_name), error = error) {
    GlorianaTextField(
      name,
      { editing.onIntent(LorebookIntent.Edit(LorebookEdit.SetName(it))) },
      Modifier.fillMaxWidth().focusRequester(editing.nameFocus),
      enabled = enabled,
      error = error,
      keyboardOptions = KeyboardOptions.Default,
    )
  }
}

@Composable
private fun AttachedToRow(page: LorebookPageState.Shown) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  LabelledField(
    stringResource(Res.string.lorebook_attached_to),
    hint = AnnotatedString(stringResource(Res.string.lorebook_attached_to_hint)),
  ) {
    if (page.places.isEmpty) {
      Text(stringResource(Res.string.lorebook_attached_to_nothing), style = type.bodyLarge, color = colors.textSubtle)
    } else {
      Text(whereNamed(page.places), style = type.bodyLarge, color = colors.text)
    }
  }
}

@Composable
private fun EntriesPanel(page: LorebookPageState.Shown, editing: LorebookEditing) {
  val entries = page.draft.entriesInSendOrder
  val enabled = !page.session.isSaving
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    PanelHeading(Res.drawable.ic_format_list_numbered, stringResource(Res.string.lorebook_entries_panel))
    PanelFrame {
      if (entries.isEmpty()) {
        PanelLine(null, stringResource(Res.string.lorebook_no_entries))
      } else {
        PanelLine(Res.drawable.ic_sort, stringResource(Res.string.lorebook_entries_sorted))
        entries.forEach { entry ->
          key(entry.id) {
            RowDivider()
            EntryRow(entry, enabled, editing)
          }
        }
      }
      RowDivider()
      AddRow(
        stringResource(Res.string.lorebook_add_entry),
        editing.onAddEntry,
        Modifier.padding(GlorianaTheme.spacing.s8),
        ListDensity.Pane,
        enabled = enabled,
      )
    }
  }
}

@Composable
private fun PanelLine(icon: DrawableResource?, text: String) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Row(
    Modifier.padding(horizontal = spacing.s16, vertical = spacing.s12),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s6),
  ) {
    if (icon != null) Icon(painterResource(icon), null, Modifier.size(LineIconSize), tint = colors.textSubtle)
    Text(text, style = GlorianaTheme.type.material.bodySmall, color = colors.textSubtle)
  }
}

@Composable
private fun EntryRow(entry: LorebookEntry, enabled: Boolean, editing: LorebookEditing) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val fields = entry.fields
  val on = !fields.disabled
  val name = entryName(fields)
  val nameTone = if (on && !name.isPlaceholder) colors.text else colors.textSubtle
  val lineTone = if (on) colors.textMuted else colors.textSubtle
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = entryRowHeight)
      .tappable(GlorianaTheme.shapes.control) { editing.onOpenEntry(entry.id) }
      .padding(horizontal = spacing.s16, vertical = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Column(Modifier.weight(1f)) {
      Text(name.text, style = type.titleMedium, color = nameTone, maxLines = 1, overflow = TextOverflow.Ellipsis)
      KeysLine(fields.constant, fields.keys, lineTone)
      Text(
        entryPlaceLine(fields),
        style = type.bodySmall,
        color = colors.textSubtle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    GlorianaSwitch(
      on,
      { editing.onIntent(LorebookIntent.Edit(LorebookEdit.SetEntryOn(entry.id, it))) },
      enabled = enabled,
      label = stringResource(Res.string.lorebook_entry_on_for, name.text),
    )
  }
}

@Composable
private fun KeysLine(constant: Boolean, keys: List<String>, tone: Color) {
  val type = GlorianaTheme.type.material
  if (constant) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      Icon(painterResource(Res.drawable.ic_push_pin), null, Modifier.size(LineIconSize), tint = tone)
      Text(stringResource(Res.string.lorebook_entry_always), style = type.bodyMedium, color = tone, maxLines = 1)
    }
  } else {
    Text(
      keys.filter { it.isNotBlank() }.joinToString(", "),
      style = type.bodyMedium,
      color = tone,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
