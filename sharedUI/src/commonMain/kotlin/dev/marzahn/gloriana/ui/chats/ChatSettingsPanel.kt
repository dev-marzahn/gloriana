package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.ui.components.EditPencil
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.IconButtonKind
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.RowDivider
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.lorebooks.attach.AttachLorebookPicker
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooksActions
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooksPage
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooksShown
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_character_deleted
import dev.marzahn.gloriana.ui.resources.chat_lorebooks
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.chat_settings_change_line
import dev.marzahn.gloriana.ui.resources.chat_settings_chat
import dev.marzahn.gloriana.ui.resources.chat_settings_not_set
import dev.marzahn.gloriana.ui.resources.chat_settings_started
import dev.marzahn.gloriana.ui.resources.chat_settings_this_chat
import dev.marzahn.gloriana.ui.resources.summary_title
import dev.marzahn.gloriana.ui.resources.context_logs
import dev.marzahn.gloriana.ui.resources.context_logs_count
import dev.marzahn.gloriana.ui.resources.delete_chat
import dev.marzahn.gloriana.ui.resources.export_chat
import dev.marzahn.gloriana.ui.resources.export_chat_line
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_delete
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.resources.ic_file_save_20
import dev.marzahn.gloriana.ui.resources.ic_menu_book
import dev.marzahn.gloriana.ui.resources.ic_receipt_long
import dev.marzahn.gloriana.ui.resources.ic_summarize_20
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
private val PencilSize = 32.dp
private val RowMinHeight = 52.dp
private val ValueRowMinHeight = 64.dp
private val PanelAvatarSize = 72.dp

internal enum class RowTone { Normal, Danger }

internal class RowEdit(val name: String, val onClick: () -> Unit)

class PanelActions(
  val onOpen: () -> Unit,
  val onClose: () -> Unit,
  val onShow: (PanelSubpage?) -> Unit,
  val onPick: (PickerKind, Uuid) -> Unit,
  val onAttachLorebook: (Uuid) -> Unit,
  val onDetachLorebook: (Uuid) -> Unit,
  val onRename: () -> Unit,
  val onOpenContextLogs: () -> Unit,
  val onExport: () -> Unit,
  val onDelete: () -> Unit,
  val onOpenCharacter: (Uuid) -> Unit,
  val onOpenSummary: () -> Unit,
  val onSetChatTierOverride: (RenderingTier?) -> Unit,
  val onSetChatScriptsAllowed: (Boolean) -> Unit,
  val onOpenItem: (PickerKind, Uuid) -> Unit,
  val onOpenLorebook: (Uuid) -> Unit,
)

@Composable
internal fun ColumnScope.ChatSettingsPanel(
  page: ChatPage,
  subpage: PanelSubpage?,
  times: ChatTimes,
  actions: PanelActions,
  regexSlot: ChatRegexPanelSlot = ChatRegexPanelSlot.None,
) {
  when (subpage) {
    is PanelSubpage.Picking -> PanelPicker(page, subpage.kind, actions)
    PanelSubpage.Lorebooks -> ChatLorebooksPage(
      ChatLorebooksShown(page.lorebooks, page.personaName),
      ChatLorebooksActions(
        onBack = { actions.onShow(null) },
        onAttach = { actions.onShow(PanelSubpage.AttachingLorebook) },
        onDetach = actions.onDetachLorebook,
        onEdit = actions.onOpenLorebook,
      ),
    )
    PanelSubpage.AttachingLorebook -> AttachLorebookPicker(
      page.lorebooks.choices(page.chat.title),
      PickerExit.Back,
      onAttach = { id ->
        actions.onAttachLorebook(id)
        actions.onShow(PanelSubpage.Lorebooks)
      },
      onExit = { actions.onShow(PanelSubpage.Lorebooks) },
    )
    PanelSubpage.DrawMessages -> DrawMessagesPicker(
      current = page.display.chatOverride,
      onPick = { tier ->
        actions.onSetChatTierOverride(tier)
        actions.onShow(null)
      },
      onExit = { actions.onShow(null) },
    )
    PanelSubpage.RegexSets -> when (regexSlot) {
      is ChatRegexPanelSlot.Attached -> with(regexSlot) {
        ListPage(
          page = page,
          onBack = { actions.onShow(null) },
          onAttach = { actions.onShow(PanelSubpage.AttachingRegexSet) },
        )
      }
      ChatRegexPanelSlot.None -> PanelMain(page, times, actions, regexSlot)
    }
    PanelSubpage.AttachingRegexSet -> when (regexSlot) {
      is ChatRegexPanelSlot.Attached -> with(regexSlot) {
        AttachPage(page = page, onBack = { actions.onShow(PanelSubpage.RegexSets) })
      }
      ChatRegexPanelSlot.None -> PanelMain(page, times, actions, regexSlot)
    }
    null -> PanelMain(page, times, actions, regexSlot)
  }
}

@Composable
private fun ColumnScope.PanelPicker(page: ChatPage, kind: PickerKind, actions: PanelActions) {
  val choices = PickerChoices(kind, page.choices.of(kind), page.chat.picks[kind], Res.string.picker_in_this_chat)
  ChoicePicker(
    choices,
    PickerExit.Back,
    onPick = { id ->
      actions.onPick(kind, id)
      actions.onShow(null)
    },
    onExit = { actions.onShow(null) },
  )
}

@Composable
private fun ColumnScope.PanelMain(
  page: ChatPage,
  times: ChatTimes,
  actions: PanelActions,
  regexSlot: ChatRegexPanelSlot,
) {
  val spacing = GlorianaTheme.spacing
  Column(
    Modifier
      .weight(1f)
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(start = spacing.s16, end = spacing.s16, bottom = spacing.s16),
  ) {
    PanelHeading(stringResource(Res.string.chat_settings), Modifier.fillMaxWidth().height(spacing.s16))
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      CharacterBlock(page, times, actions.onOpenCharacter)
      if (page.canGoOn) ThisChatGroup(page, actions, regexSlot)
      DisplayGroup(page, actions)
      ChatGroup(page, actions)
    }
  }
}

@Composable
private fun PanelHeading(text: String, modifier: Modifier = Modifier) {
  Spacer(
    modifier.semantics {
      heading()
      contentDescription = text
    },
  )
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
private fun ThisChatGroup(page: ChatPage, actions: PanelActions, regexSlot: ChatRegexPanelSlot) {
  GroupLabel(stringResource(Res.string.chat_settings_this_chat), GlorianaTheme.spacing.s12)
  PanelFrame {
    PickerKind.entries.forEachIndexed { index, kind ->
      if (index > 0) RowDivider()
      val picked = page.choices.picked(kind, page.chat.picks)
      PanelRow(
        kind.icon,
        stringResource(kind.title),
        value = picked?.name ?: stringResource(Res.string.chat_settings_not_set),
        onClick = { actions.onShow(PanelSubpage.Picking(kind)) },
        edit = picked?.let { RowEdit(it.name) { actions.onOpenItem(kind, it.id) } },
      )
    }
    RowDivider()
    PanelRow(
      Res.drawable.ic_menu_book,
      stringResource(Res.string.chat_lorebooks),
      value = page.lorebooks.count.toString(),
      onClick = { actions.onShow(PanelSubpage.Lorebooks) },
    )
    if (regexSlot is ChatRegexPanelSlot.Attached) {
      RowDivider()
      regexSlot.Row(page) { actions.onShow(PanelSubpage.RegexSets) }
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
      Res.drawable.ic_summarize_20,
      stringResource(Res.string.summary_title),
      value = summaryRowValue(page.summary),
      onClick = actions.onOpenSummary,
    )
    RowDivider()
    PanelRow(
      Res.drawable.ic_receipt_long,
      stringResource(Res.string.context_logs),
      value = when (val logs = page.logs) {
        is KeptLogs.Known -> pluralStringResource(Res.plurals.context_logs_count, logs.ids.size, logs.ids.size)
        KeptLogs.Unknown -> null
      },
      onClick = actions.onOpenContextLogs,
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
private fun PanelLine(text: String) {
  Text(
    text,
    Modifier.padding(horizontal = GlorianaTheme.spacing.s12),
    style = GlorianaTheme.type.material.bodySmall,
    color = GlorianaTheme.colors.textSubtle,
  )
}

@Composable
internal fun PanelRow(
  icon: DrawableResource,
  label: String,
  value: String?,
  onClick: () -> Unit,
  enabled: Boolean = true,
  opens: Boolean = true,
  tone: RowTone = RowTone.Normal,
  edit: RowEdit? = null,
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
  val hasValue = !value.isNullOrEmpty()
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = if (hasValue) ValueRowMinHeight else RowMinHeight)
      .tappable(GlorianaTheme.shapes.control, enabled = enabled, onClick = onClick)
      .padding(horizontal = spacing.s16),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(painterResource(icon), null, Modifier.size(RowIconSize), tint = iconTint.copy(alpha = alpha))
    Spacer(Modifier.width(spacing.s12))
    Column(Modifier.weight(1f).padding(vertical = spacing.s10)) {
      Text(label, style = GlorianaTheme.type.material.bodyLarge, color = tint.copy(alpha = alpha))
      if (hasValue) {
        Text(
          value,
          Modifier.fillMaxWidth(),
          style = GlorianaTheme.type.material.bodyMedium,
          color = colors.textMuted.copy(alpha = alpha),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    PanelRowTrailing(opens, edit)
  }
}

@Composable
private fun RowScope.PanelRowTrailing(opens: Boolean, edit: RowEdit?) {
  val spacing = GlorianaTheme.spacing
  val editGap = GlorianaTheme.widthClass.gapPast(PencilSize, spacing.s12)
  if (edit != null) {
    Spacer(Modifier.width(editGap))
    EditPencil(edit.name, edit.onClick, size = PencilSize, kind = IconButtonKind.Tonal)
  }
  if (opens) {
    Spacer(Modifier.width(if (edit != null) editGap else spacing.s12))
    Icon(
      painterResource(Res.drawable.ic_chevron_right),
      null,
      Modifier.size(ChevronSize),
      tint = GlorianaTheme.colors.textMuted,
    )
  }
}
