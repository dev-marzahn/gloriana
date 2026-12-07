package dev.marzahn.gloriana.ui.connections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.HeldSecrets
import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.logic.connection.heldSecrets
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.SheetButtons
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.ItemDeleteQuestion
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.connection_delete_summary_paused
import dev.marzahn.gloriana.ui.resources.connection_delete_summary_to_current_chat
import dev.marzahn.gloriana.ui.resources.connection_delete_summary_to_default
import dev.marzahn.gloriana.ui.resources.create_connection
import dev.marzahn.gloriana.ui.resources.create_connection_text
import dev.marzahn.gloriana.ui.resources.delete_connection_both
import dev.marzahn.gloriana.ui.resources.delete_connection_chats
import dev.marzahn.gloriana.ui.resources.delete_connection_chats_cleared
import dev.marzahn.gloriana.ui.resources.delete_connection_default
import dev.marzahn.gloriana.ui.resources.delete_connection_headers
import dev.marzahn.gloriana.ui.resources.delete_connection_key
import dev.marzahn.gloriana.ui.resources.ic_edit_note_20
import dev.marzahn.gloriana.ui.resources.ic_hub_20
import dev.marzahn.gloriana.ui.resources.joined_by_dot
import dev.marzahn.gloriana.ui.resources.template_from_nothing
import dev.marzahn.gloriana.ui.resources.template_from_nothing_text
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.SheetStyle
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val TemplateRowHeight = 56.dp

@Composable
fun DeleteConnectionQuestion(
  connection: Connection,
  isDefault: Boolean,
  summaries: SummariesOnDelete,
  work: ItemWork,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val name = connection.fields.name
  val held = when (connection.heldSecrets) {
    HeldSecrets.KeyAndHeaderValues -> Res.string.delete_connection_both
    HeldSecrets.Key -> Res.string.delete_connection_key
    HeldSecrets.HeaderValues -> Res.string.delete_connection_headers
    null -> null
  }
  ItemDeleteQuestion(
    work,
    name,
    lines = { impact ->
      listOfNotNull(
        held?.let { stringResource(it) },
        if (isDefault) stringResource(Res.string.delete_connection_default, name) else null,
        chatsLine(impact),
        summariesLine(summaries),
        pausedLine(summaries, impact),
      )
    },
    onConfirm = onConfirm,
    onDismiss = onDismiss,
  )
}

@Composable
private fun summariesLine(summaries: SummariesOnDelete): String? = when (summaries) {
  is SummariesOnDelete.MoveToDefault ->
    stringResource(Res.string.connection_delete_summary_to_default, summaries.default)
  SummariesOnDelete.MoveToCurrentChat -> stringResource(Res.string.connection_delete_summary_to_current_chat)
  SummariesOnDelete.Unaffected, SummariesOnDelete.StayOnCurrentChat -> null
}

@Composable
private fun pausedLine(summaries: SummariesOnDelete, impact: DeleteImpact): String? =
  if (summaries is SummariesOnDelete.EndOnCurrentChat && impact is DeleteImpact.LeavesChats) {
    pluralStringResource(Res.plurals.connection_delete_summary_paused, impact.chats)
  } else {
    null
  }

@Composable
private fun chatsLine(impact: DeleteImpact): String? = when (impact) {
  is DeleteImpact.MovesChats ->
    pluralStringResource(Res.plurals.delete_connection_chats, impact.chats, impact.chats, impact.to)
  is DeleteImpact.LeavesChats ->
    pluralStringResource(Res.plurals.delete_connection_chats_cleared, impact.chats, impact.chats)
  DeleteImpact.NoChats, DeleteImpact.Unknown -> null
}

@Composable
fun CreateConnectionSheet(onPick: (NewConnectionStart) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
  val type = GlorianaTheme.type.material
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  GlorianaSheet(onDismiss, modifier) {
    Text(stringResource(Res.string.create_connection), style = type.headlineSmall, color = colors.text)
    Text(
      stringResource(Res.string.create_connection_text),
      Modifier.padding(top = spacing.s8, bottom = spacing.s16),
      style = type.bodyMedium,
      color = colors.textMuted,
    )
    NewConnectionStart.choices.forEach { start -> TemplateRow(start, { onPick(start) }) }
    if (GlorianaTheme.widthClass.sheetStyle == SheetStyle.Dialog) {
      SheetButtons(Modifier.padding(top = spacing.s16)) { buttonModifier ->
        GlorianaButton(stringResource(Res.string.cancel), onDismiss, buttonModifier, kind = ButtonKind.Ghost)
      }
    }
  }
}

@Composable
internal fun TemplateRow(
  start: NewConnectionStart,
  onClick: () -> Unit,
  trailing: (@Composable () -> Unit)? = null,
) {
  val type = GlorianaTheme.type.material
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val title: String
  val line: String
  when (start) {
    is NewConnectionStart.FromTemplate -> {
      title = start.template.templateName
      line = stringResource(
        Res.string.joined_by_dot,
        stringResource(start.template.format.label),
        hostOf(start.template.baseUrl),
      )
    }
    NewConnectionStart.FromNothing -> {
      title = stringResource(Res.string.template_from_nothing)
      line = stringResource(Res.string.template_from_nothing_text)
    }
  }
  val icon = if (start == NewConnectionStart.FromNothing) Res.drawable.ic_edit_note_20 else Res.drawable.ic_hub_20
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = TemplateRowHeight)
      .tappable(GlorianaTheme.shapes.control, onClick = onClick)
      .padding(horizontal = spacing.s8, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    RowTile(icon, ListDensity.Screen)
    Column(Modifier.weight(1f)) {
      Text(title, style = type.titleMedium, color = colors.text)
      Text(line, style = type.bodyMedium, color = colors.textMuted)
    }
    trailing?.invoke()
  }
}
