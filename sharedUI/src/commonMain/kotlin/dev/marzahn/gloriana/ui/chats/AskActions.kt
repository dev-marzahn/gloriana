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
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.UnlockPromptSheet
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.connection_for_chat
import dev.marzahn.gloriana.ui.resources.connection_for_chat_subtitle
import dev.marzahn.gloriana.ui.resources.create_connection
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.delete_chat_text
import dev.marzahn.gloriana.ui.resources.delete_chat_title
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.no_connection_yet
import dev.marzahn.gloriana.ui.resources.no_connection_yet_text
import dev.marzahn.gloriana.ui.resources.picker_in_this_chat
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

class AskActions(
  val onDismiss: () -> Unit,
  val onSendWith: (Uuid) -> Unit,
  val onCreateConnection: () -> Unit,
  val onConfirmDelete: () -> Unit,
  val onRename: (String) -> Unit,
  val onPassphrase: (PassphraseIntent) -> Unit,
)

@Composable
internal fun ChatAskShown(ask: ChatAsk, page: ChatPage, actions: AskActions) {
  when (ask) {
    ChatAsk.PickConnectionToSend -> PickerDialog(actions.onDismiss) { frame ->
      val connections = page.choices.of(PickerKind.Connection)
      ChoicePicker(
        PickerChoices(PickerKind.Connection, connections, null, Res.string.picker_in_this_chat),
        frame.exit,
        onPick = actions.onSendWith,
        onExit = actions.onDismiss,
        title = stringResource(Res.string.connection_for_chat),
        subtitle = stringResource(Res.string.connection_for_chat_subtitle),
      )
    }
    ChatAsk.NoConnectionYet -> NoConnectionYetSheet(actions)
    is ChatAsk.ConfirmDelete -> {
      val count = page.messages.size
      GlorianaConfirmation(
        Confirmation(
          title = stringResource(Res.string.delete_chat_title),
          lines = listOf(pluralStringResource(Res.plurals.delete_chat_text, count, page.name, count)),
          confirmLabel = stringResource(Res.string.delete),
        ),
        onConfirm = actions.onConfirmDelete,
        onDismiss = actions.onDismiss,
        busy = ask.busy,
      )
    }
    is ChatAsk.Unlock -> UnlockPromptSheet(ask.prompt, actions.onPassphrase)
    is ChatAsk.Rename -> RenameChatPrompt(ask, page, actions.onRename, actions.onDismiss)
  }
}

@Composable
private fun NoConnectionYetSheet(actions: AskActions) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  GlorianaSheet(actions.onDismiss) {
    Text(stringResource(Res.string.no_connection_yet), style = type.headlineSmall, color = colors.text)
    Text(
      stringResource(Res.string.no_connection_yet_text),
      Modifier.padding(top = spacing.s8, bottom = spacing.s24),
      style = type.bodyMedium,
      color = colors.textMuted,
    )
    SheetButtons { button ->
      GlorianaButton(stringResource(Res.string.cancel), actions.onDismiss, button)
      GlorianaButton(
        stringResource(Res.string.create_connection),
        actions.onCreateConnection,
        button,
        kind = ButtonKind.Primary,
        icon = Res.drawable.ic_arrow_forward_20,
      )
    }
  }
}
