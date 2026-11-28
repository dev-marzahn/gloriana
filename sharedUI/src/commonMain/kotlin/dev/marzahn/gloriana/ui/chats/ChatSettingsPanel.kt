package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.chat_settings_change_line
import dev.marzahn.gloriana.ui.resources.chat_settings_chat
import dev.marzahn.gloriana.ui.resources.chat_settings_not_set
import dev.marzahn.gloriana.ui.resources.chat_settings_started
import dev.marzahn.gloriana.ui.resources.chat_settings_this_chat
import dev.marzahn.gloriana.ui.resources.delete_chat
import dev.marzahn.gloriana.ui.resources.export_chat
import dev.marzahn.gloriana.ui.resources.export_chat_line
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.ic_file_save_20
import dev.marzahn.gloriana.ui.resources.not_while_writing
import dev.marzahn.gloriana.ui.resources.picker_in_this_chat
import dev.marzahn.gloriana.ui.theme.DISABLED_ALPHA
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val RowIconSize = 20.dp
private val ChevronSize = 20.dp
private val RowMinHeight = 52.dp
private val PanelAvatarSize = 48.dp
private val ChatSettingKinds = listOf(PickerKind.Persona, PickerKind.Connection, PickerKind.Preset)

private enum class RowTone { Normal, Danger }

class PanelActions(
  val onClose: () -> Unit,
  val onOpenPicker: (PickerKind?) -> Unit,
  val onPick: (PickerKind, Uuid) -> Unit,
  val onExport: () -> Unit,
  val onDelete: () -> Unit,
)

@Composable
internal fun ColumnScope.ChatSettingsPanel(
  page: ChatPage,
  picking: PickerKind?,
  times: ChatTimes,
  actions: PanelActions,
) {
  if (picking != null) {
    val choices = PickerChoices(
      picking,
      page.choices.of(picking),
      page.chat.picks[picking],
      Res.string.picker_in_this_chat,
    )
    ChoicePicker(
      choices,
      PickerExit.Back,
      onPick = { id ->
        actions.onPick(picking, id)
        actions.onOpenPicker(null)
      },
      onExit = { actions.onOpenPicker(null) },
    )
    return
  }
  val spacing = GlorianaTheme.spacing
  PickerHeader(stringResource(Res.string.chat_settings), PickerExit.Close, actions.onClose)
  Column(
    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(spacing.s16),
    verticalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    CharacterBlock(page, times)
    if (page.canGoOn) ThisChatGroup(page, actions)
    ChatGroup(page, actions)
  }
}

@Composable
private fun CharacterBlock(page: ChatPage, times: ChatTimes) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val count = page.messages.size
  Row(
    Modifier.padding(bottom = GlorianaTheme.spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12),
  ) {
    ChatAvatar(page.speaker.picture, PanelAvatarSize)
    Column(Modifier.weight(1f)) {
      Text(page.title, style = type.titleMedium, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(
        pluralStringResource(Res.plurals.chat_settings_started, count, times.date(page.chat.startedAt), count),
        style = type.bodyMedium,
        color = colors.textMuted,
      )
    }
  }
}

@Composable
private fun ThisChatGroup(page: ChatPage, actions: PanelActions) {
  GroupLabel(stringResource(Res.string.chat_settings_this_chat))
  PanelFrame {
    ChatSettingKinds.forEachIndexed { index, kind ->
      if (index > 0) RowDivider()
      PanelRow(
        kind.icon,
        stringResource(kind.title),
        value = page.picked(kind)?.name ?: stringResource(Res.string.chat_settings_not_set),
        onClick = { actions.onOpenPicker(kind) },
      )
    }
  }
  PanelLine(stringResource(Res.string.chat_settings_change_line))
}

@Composable
private fun ChatGroup(page: ChatPage, actions: PanelActions) {
  val enabled = !page.writing
  GroupLabel(stringResource(Res.string.chat_settings_chat))
  PanelFrame {
    PanelRow(
      Res.drawable.ic_file_save_20,
      stringResource(Res.string.export_chat),
      value = stringResource(Res.string.export_chat_line),
      onClick = actions.onExport,
      enabled = enabled,
      opens = false,
    )
    RowDivider()
    PanelRow(
      Res.drawable.ic_delete,
      stringResource(Res.string.delete_chat),
      value = null,
      onClick = actions.onDelete,
      enabled = enabled,
      opens = false,
      tone = RowTone.Danger,
    )
  }
  if (!enabled) PanelLine(stringResource(Res.string.not_while_writing))
}

@Composable
private fun RowDivider() = HorizontalDivider(thickness = 1.dp, color = GlorianaTheme.colors.borderSubtle)

@Composable
private fun PanelLine(text: String) {
  Text(
    text,
    Modifier.padding(horizontal = GlorianaTheme.spacing.s12),
    style = GlorianaTheme.type.material.bodySmall,
    color = GlorianaTheme.colors.textSubtle,
  )
}

@Composable
private fun PanelRow(
  icon: DrawableResource,
  label: String,
  value: String?,
  onClick: () -> Unit,
  enabled: Boolean = true,
  opens: Boolean = true,
  tone: RowTone = RowTone.Normal,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val alpha = if (enabled) 1f else DISABLED_ALPHA
  val tint = when (tone) {
    RowTone.Normal -> colors.text
    RowTone.Danger -> colors.dangerText
  }
  val iconTint = when (tone) {
    RowTone.Normal -> colors.textMuted
    RowTone.Danger -> colors.dangerText
  }
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = RowMinHeight)
      .tappable(GlorianaTheme.shapes.control, enabled = enabled, onClick = onClick)
      .padding(horizontal = spacing.s16, vertical = spacing.s12),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Icon(painterResource(icon), null, Modifier.size(RowIconSize), tint = iconTint.copy(alpha = alpha))
    Text(label, style = GlorianaTheme.type.material.bodyLarge, color = tint.copy(alpha = alpha))
    Text(
      value.orEmpty(),
      Modifier.weight(1f),
      style = GlorianaTheme.type.material.bodyMedium,
      color = colors.textMuted.copy(alpha = alpha),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.End,
    )
    if (opens) {
      Icon(painterResource(Res.drawable.ic_chevron_right), null, Modifier.size(ChevronSize), tint = colors.textMuted)
    }
  }
}
