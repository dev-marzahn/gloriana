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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.ui.components.GlorianaRadioRow
import dev.marzahn.gloriana.ui.components.GlorianaSwitch
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.RowDivider
import dev.marzahn.gloriana.ui.components.SingleChoiceSheet
import dev.marzahn.gloriana.ui.components.ToggleableRow
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_settings_display
import dev.marzahn.gloriana.ui.resources.draw_message_native_line
import dev.marzahn.gloriana.ui.resources.draw_message_same_as_chat
import dev.marzahn.gloriana.ui.resources.draw_message_same_as_chat_auto
import dev.marzahn.gloriana.ui.resources.draw_message_same_as_chat_native
import dev.marzahn.gloriana.ui.resources.draw_message_same_as_chat_web
import dev.marzahn.gloriana.ui.resources.draw_message_text
import dev.marzahn.gloriana.ui.resources.draw_message_title
import dev.marzahn.gloriana.ui.resources.draw_message_web_line
import dev.marzahn.gloriana.ui.resources.draw_messages
import dev.marzahn.gloriana.ui.resources.draw_messages_auto_line
import dev.marzahn.gloriana.ui.resources.draw_messages_native_line
import dev.marzahn.gloriana.ui.resources.draw_messages_subtitle
import dev.marzahn.gloriana.ui.resources.draw_messages_web_line
import dev.marzahn.gloriana.ui.resources.draw_tier_automatic
import dev.marzahn.gloriana.ui.resources.draw_tier_native
import dev.marzahn.gloriana.ui.resources.draw_tier_web
import dev.marzahn.gloriana.ui.resources.ic_code_20
import dev.marzahn.gloriana.ui.resources.ic_wysiwyg_20
import dev.marzahn.gloriana.ui.resources.scripts_in_this_chat
import dev.marzahn.gloriana.ui.resources.scripts_in_this_chat_ask
import dev.marzahn.gloriana.ui.resources.scripts_in_this_chat_ask_line
import dev.marzahn.gloriana.ui.resources.scripts_in_this_chat_running
import dev.marzahn.gloriana.ui.resources.scripts_in_this_chat_running_line
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val DisplayRowIconSize = 20.dp
private val DisplayRowMinHeight = 52.dp
private val TierChoices: List<RenderingTier?> = listOf(null, RenderingTier.Native, RenderingTier.Web)

internal val RenderingTier?.chatChoiceLabel: StringResource
  get() = when (this) {
    null -> Res.string.draw_tier_automatic
    RenderingTier.Native -> Res.string.draw_tier_native
    RenderingTier.Web -> Res.string.draw_tier_web
  }

private val RenderingTier?.chatChoiceLine: StringResource
  get() = when (this) {
    null -> Res.string.draw_messages_auto_line
    RenderingTier.Native -> Res.string.draw_messages_native_line
    RenderingTier.Web -> Res.string.draw_messages_web_line
  }

private val RenderingTier?.messageChoiceLabel: StringResource
  get() = when (this) {
    null -> Res.string.draw_message_same_as_chat
    RenderingTier.Native -> Res.string.draw_tier_native
    RenderingTier.Web -> Res.string.draw_tier_web
  }

private fun RenderingTier?.messageChoiceLine(chatOverride: RenderingTier?): StringResource = when (this) {
  null -> when (chatOverride) {
    null -> Res.string.draw_message_same_as_chat_auto
    RenderingTier.Native -> Res.string.draw_message_same_as_chat_native
    RenderingTier.Web -> Res.string.draw_message_same_as_chat_web
  }
  RenderingTier.Native -> Res.string.draw_message_native_line
  RenderingTier.Web -> Res.string.draw_message_web_line
}

@Composable
internal fun DrawMessageSheet(
  current: RenderingTier?,
  chatOverride: RenderingTier?,
  onPick: (RenderingTier?) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  SingleChoiceSheet(
    title = stringResource(Res.string.draw_message_title),
    subtitle = stringResource(Res.string.draw_message_text),
    options = TierChoices,
    current = current,
    labelOf = { stringResource(it.messageChoiceLabel) },
    lineOf = { stringResource(it.messageChoiceLine(chatOverride)) },
    onPick = onPick,
    onDismiss = onDismiss,
    modifier = modifier,
  )
}

@Composable
internal fun ColumnScope.DrawMessagesPicker(
  current: RenderingTier?,
  onPick: (RenderingTier?) -> Unit,
  onExit: () -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val title = stringResource(Res.string.draw_messages)
  PickerHeader(
    title = title,
    exit = PickerExit.Back,
    onExit = onExit,
    subtitle = stringResource(Res.string.draw_messages_subtitle),
  )
  Column(
    Modifier
      .weight(1f)
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = spacing.s16, vertical = spacing.s8)
      .selectableGroup()
      .semantics { contentDescription = title },
  ) {
    TierChoices.forEach { option ->
      GlorianaRadioRow(
        label = stringResource(option.chatChoiceLabel),
        line = stringResource(option.chatChoiceLine),
        selected = option == current,
        onSelect = { onPick(option) },
      )
    }
  }
}

@Composable
internal fun DisplayGroup(page: ChatPage, actions: PanelActions) {
  GroupLabel(stringResource(Res.string.chat_settings_display), GlorianaTheme.spacing.s12)
  PanelFrame {
    PanelRow(
      Res.drawable.ic_wysiwyg_20,
      stringResource(Res.string.draw_messages),
      value = stringResource(page.display.chatOverride.chatChoiceLabel),
      onClick = { actions.onShow(PanelSubpage.DrawMessages) },
    )
    if (page.display.javaScript.level == JavaScriptLevel.ChatAfterFirstScript) {
      RowDivider()
      ScriptsInChatRow(
        allowed = page.display.javaScript.chatScriptsAllowed,
        onToggle = { actions.chat.on(ChatIntent.SetChatScriptsAllowed(it)) },
      )
    }
  }
}

@Composable
private fun ScriptsInChatRow(allowed: Boolean, onToggle: (Boolean) -> Unit) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val status = stringResource(
    if (allowed) Res.string.scripts_in_this_chat_running else Res.string.scripts_in_this_chat_ask,
  )
  val line = stringResource(
    if (allowed) Res.string.scripts_in_this_chat_running_line else Res.string.scripts_in_this_chat_ask_line,
  )
  ToggleableRow(allowed, Role.Switch, onToggle, Modifier.fillMaxWidth()) { source ->
    Row(
      Modifier
        .fillMaxWidth()
        .heightIn(min = DisplayRowMinHeight)
        .padding(horizontal = spacing.s16, vertical = spacing.s12),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
      Icon(painterResource(Res.drawable.ic_code_20), null, Modifier.size(DisplayRowIconSize), tint = colors.textMuted)
      Column(Modifier.weight(1f)) {
        Text(stringResource(Res.string.scripts_in_this_chat), style = type.bodyLarge, color = colors.text)
        Text(status, style = type.bodyMedium, color = colors.textMuted)
        Text(line, style = type.bodySmall, color = colors.textSubtle)
      }
      GlorianaSwitch(allowed, onCheckedChange = null, interactionSource = source)
    }
  }
}
