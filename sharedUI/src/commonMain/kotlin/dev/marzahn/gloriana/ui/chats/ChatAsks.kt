package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.Confirmation
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaConfirmation
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.SheetButtons
import dev.marzahn.gloriana.ui.components.deletingLabel
import dev.marzahn.gloriana.ui.connections.UnlockPromptSheet
import dev.marzahn.gloriana.ui.navigation.discardConfirmation
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.connection_for_chat
import dev.marzahn.gloriana.ui.resources.connection_for_chat_subtitle
import dev.marzahn.gloriana.ui.resources.create_connection
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.delete_chat_text
import dev.marzahn.gloriana.ui.resources.delete_chat_title
import dev.marzahn.gloriana.ui.resources.delete_message_text
import dev.marzahn.gloriana.ui.resources.delete_message_title
import dev.marzahn.gloriana.ui.resources.delete_message_writing
import dev.marzahn.gloriana.ui.resources.delete_messages_text
import dev.marzahn.gloriana.ui.resources.delete_messages_title
import dev.marzahn.gloriana.ui.resources.delete_messages_writing
import dev.marzahn.gloriana.ui.resources.discard_edit_text
import dev.marzahn.gloriana.ui.resources.discard_edit_title
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.no_connection_yet
import dev.marzahn.gloriana.ui.resources.no_connection_yet_text
import dev.marzahn.gloriana.ui.resources.picker_in_this_chat
import dev.marzahn.gloriana.ui.resources.two_sentences
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ChatAskShown(ask: ChatAsk, page: ChatPage, actions: ChatPageActions) {
  val onDismiss = { actions.on(ChatIntent.DismissAsk) }
  when (ask) {
    ChatAsk.PickConnectionToSend -> PickerDialog(onDismiss) { frame ->
      val connections = page.choices.of(PickerKind.Connection)
      ChoicePicker(
        PickerChoices(PickerKind.Connection, connections, null, Res.string.picker_in_this_chat),
        frame.exit,
        onPick = { actions.on(ChatIntent.SendWith(it)) },
        onExit = onDismiss,
        title = stringResource(Res.string.connection_for_chat),
        subtitle = stringResource(Res.string.connection_for_chat_subtitle),
      )
    }
    ChatAsk.NoConnectionYet ->
      NoConnectionYetSheet(onDismiss, onCreateConnection = { actions.open(ChatTarget.NewConnection) })
    is ChatAsk.ConfirmDelete -> {
      val count = page.messages.size
      GlorianaConfirmation(
        Confirmation(
          title = stringResource(Res.string.delete_chat_title),
          lines = listOf(pluralStringResource(Res.plurals.delete_chat_text, count, page.name, count)),
          confirmLabel = stringResource(Res.string.delete),
        ),
        onConfirm = { actions.on(ChatIntent.ConfirmDelete) },
        onDismiss = onDismiss,
        busyLabel = deletingLabel(ask.busy),
      )
    }
    is ChatAsk.Unlock -> UnlockPromptSheet(ask.prompt) { actions.on(ChatIntent.Passphrase(it)) }
    is ChatAsk.Rename -> RenameChatPrompt(ask, page, { actions.on(ChatIntent.Rename(it)) }, onDismiss)
    is ChatAsk.DeleteMessages -> GlorianaConfirmation(
      deleteMessagesConfirmation(ask),
      onConfirm = { actions.on(MessageIntent.ConfirmDelete) },
      onDismiss = onDismiss,
      busyLabel = deletingLabel(ask.busy),
    )
    ChatAsk.DiscardEdit -> GlorianaConfirmation(
      discardConfirmation(stringResource(Res.string.discard_edit_title), stringResource(Res.string.discard_edit_text)),
      onConfirm = { actions.on(MessageIntent.DiscardEdit) },
      onDismiss = onDismiss,
    )
    is ChatAsk.DrawMessage -> DrawMessageSheet(
      current = page.display.messageOverrides[ask.messageId],
      chatOverride = page.display.chatOverride,
      onPick = { tier -> actions.on(MessageIntent.SetDrawAs(ask.messageId, tier)) },
      onDismiss = onDismiss,
    )
  }
}

@Composable
private fun deleteMessagesConfirmation(ask: ChatAsk.DeleteMessages): Confirmation {
  val count = ask.ids.size
  val single = count == 1 && !ask.fromSelection
  val title = if (single) {
    stringResource(Res.string.delete_message_title)
  } else {
    pluralStringResource(Res.plurals.delete_messages_title, count, count)
  }
  val line = if (single) {
    pluralStringResource(Res.plurals.delete_message_text, ask.swipes, ask.swipes)
  } else {
    stringResource(Res.string.delete_messages_text)
  }
  val writing = when {
    !ask.takesWriting -> null
    single -> stringResource(Res.string.delete_message_writing)
    else -> stringResource(Res.string.delete_messages_writing)
  }
  return Confirmation(
    title = title,
    lines = listOf(writing?.let { stringResource(Res.string.two_sentences, line, it) } ?: line),
    confirmLabel = stringResource(Res.string.delete),
  )
}

@Composable
private fun NoConnectionYetSheet(onDismiss: () -> Unit, onCreateConnection: () -> Unit) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  GlorianaSheet(onDismiss) {
    Text(stringResource(Res.string.no_connection_yet), style = type.headlineSmall, color = colors.text)
    Text(
      stringResource(Res.string.no_connection_yet_text),
      Modifier.padding(top = spacing.s8, bottom = spacing.s24),
      style = type.bodyMedium,
      color = colors.textMuted,
    )
    SheetButtons { button ->
      GlorianaButton(stringResource(Res.string.cancel), onDismiss, button)
      GlorianaButton(
        stringResource(Res.string.create_connection),
        onCreateConnection,
        button,
        kind = ButtonKind.Primary,
        icon = Res.drawable.ic_arrow_forward_20,
      )
    }
  }
}
