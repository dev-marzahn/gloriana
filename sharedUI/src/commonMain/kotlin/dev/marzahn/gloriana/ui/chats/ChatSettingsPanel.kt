package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.Edge
import dev.marzahn.gloriana.ui.components.EdgeIcon
import dev.marzahn.gloriana.ui.components.EdgeIconButton
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_character_deleted
import dev.marzahn.gloriana.ui.resources.chat_settings_change_line
import dev.marzahn.gloriana.ui.resources.chat_settings_chat
import dev.marzahn.gloriana.ui.resources.chat_settings_close
import dev.marzahn.gloriana.ui.resources.chat_settings_not_set
import dev.marzahn.gloriana.ui.resources.chat_settings_started
import dev.marzahn.gloriana.ui.resources.chat_settings_this_chat
import dev.marzahn.gloriana.ui.resources.delete_chat
import dev.marzahn.gloriana.ui.resources.export_chat
import dev.marzahn.gloriana.ui.resources.export_chat_line
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.resources.ic_file_save_20
import dev.marzahn.gloriana.ui.resources.not_while_writing
import dev.marzahn.gloriana.ui.resources.open_character_page
import dev.marzahn.gloriana.ui.resources.picker_in_this_chat
import dev.marzahn.gloriana.ui.resources.rename_chat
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
private val PanelAvatarSize = 72.dp
private val FirstBlockInset = 56.dp
private val CloseRowHeight = 56.dp

private enum class RowTone { Normal, Danger }

class PanelActions(
  val onClose: () -> Unit,
  val onOpenPicker: (PickerKind?) -> Unit,
  val onPick: (PickerKind, Uuid) -> Unit,
  val onRename: () -> Unit,
  val onExport: () -> Unit,
  val onDelete: () -> Unit,
  val onOpenCharacter: (Uuid) -> Unit,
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
  Column(
    Modifier
      .weight(1f)
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(bottom = spacing.s16),
    verticalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    Box(Modifier.fillMaxWidth().semantics { isTraversalGroup = true }) {
      CloseButton(actions.onClose, Modifier.align(Alignment.TopEnd).semantics { traversalIndex = -1f })
      CharacterBlock(
        page,
        times,
        actions.onOpenCharacter,
        Modifier.padding(start = FirstBlockInset, top = spacing.s8, end = FirstBlockInset),
      )
    }
    Column(Modifier.padding(horizontal = spacing.s16), verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      if (page.canGoOn) ThisChatGroup(page, actions)
      ChatGroup(page, actions)
    }
  }
}

@Composable
private fun CloseButton(onClose: () -> Unit, modifier: Modifier = Modifier) {
  Box(modifier.height(CloseRowHeight), contentAlignment = Alignment.CenterEnd) {
    EdgeIconButton(
      EdgeIcon.Close,
      stringResource(Res.string.chat_settings_close),
      onClose,
      Edge.End,
      GlorianaTheme.spacing.s16,
    )
  }
}

@Composable
private fun CharacterBlock(
  page: ChatPage,
  times: ChatTimes,
  onOpenCharacter: (Uuid) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val speaker = page.speaker
  val line = characterLine(page, times)
  val opens = when (speaker) {
    is ChatSpeaker.Of -> {
      val label = stringResource(Res.string.open_character_page, page.name, line)
      Modifier
        .pointerHoverIcon(PointerIcon.Hand)
        .tappable(GlorianaTheme.shapes.panel) { onOpenCharacter(speaker.id) }
        .clearAndSetSemantics { contentDescription = label }
    }
    ChatSpeaker.Deleted -> Modifier
  }
  Column(
    modifier.padding(bottom = spacing.s8).fillMaxWidth().then(opens).padding(spacing.s8),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    ChatAvatar(speaker.picture, PanelAvatarSize)
    Spacer(Modifier.height(spacing.s12))
    Text(
      page.name,
      style = type.titleLarge,
      color = colors.text,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center,
    )
    Text(line, style = type.bodyMedium, color = colors.textMuted, textAlign = TextAlign.Center)
  }
}

@Composable
private fun characterLine(page: ChatPage, times: ChatTimes): String = when (page.speaker) {
  is ChatSpeaker.Of -> {
    val count = page.messages.size
    pluralStringResource(Res.plurals.chat_settings_started, count, times.date(page.chat.startedAt), count)
  }
  ChatSpeaker.Deleted -> stringResource(Res.string.chat_character_deleted)
}

@Composable
private fun ThisChatGroup(page: ChatPage, actions: PanelActions) {
  GroupLabel(stringResource(Res.string.chat_settings_this_chat), GlorianaTheme.spacing.s12)
  PanelFrame {
    PickerKind.entries.forEachIndexed { index, kind ->
      if (index > 0) RowDivider()
      PanelRow(
        kind.icon,
        stringResource(kind.title),
        value = page.choices.picked(kind, page.chat.picks)?.name ?: stringResource(Res.string.chat_settings_not_set),
        onClick = { actions.onOpenPicker(kind) },
      )
    }
  }
  PanelLine(stringResource(Res.string.chat_settings_change_line))
}

@Composable
private fun ChatGroup(page: ChatPage, actions: PanelActions) {
  val enabled = !page.writing
  GroupLabel(stringResource(Res.string.chat_settings_chat), GlorianaTheme.spacing.s12)
  PanelFrame {
    PanelRow(
      Res.drawable.ic_edit,
      stringResource(Res.string.rename_chat),
      value = page.chat.title,
      onClick = actions.onRename,
      opens = false,
    )
    RowDivider()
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
