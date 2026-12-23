package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import dev.marzahn.gloriana.logic.chat.CHAT_TITLE_MAX_LENGTH
import dev.marzahn.gloriana.logic.chat.ChatTitle
import dev.marzahn.gloriana.logic.chat.ChatTitleCheck
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.FieldNote
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PageAnswer
import dev.marzahn.gloriana.ui.components.SheetButtons
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.rename
import dev.marzahn.gloriana.ui.resources.rename_chat
import dev.marzahn.gloriana.ui.resources.rename_chat_count
import dev.marzahn.gloriana.ui.resources.rename_chat_empty
import dev.marzahn.gloriana.ui.resources.rename_chat_failed
import dev.marzahn.gloriana.ui.resources.rename_chat_failed_detail
import dev.marzahn.gloriana.ui.resources.rename_chat_field
import dev.marzahn.gloriana.ui.resources.rename_chat_line
import dev.marzahn.gloriana.ui.resources.rename_chat_line_kept
import dev.marzahn.gloriana.ui.resources.rename_chat_storage_full
import dev.marzahn.gloriana.ui.resources.rename_chat_storage_full_detail
import dev.marzahn.gloriana.ui.resources.rename_chat_too_long
import dev.marzahn.gloriana.ui.resources.renaming
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.SheetStyle
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun RenameChatPrompt(
  prompt: ChatAsk.Rename,
  page: ChatPage,
  onRename: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val colors = GlorianaTheme.colors
  var typed by rememberSaveable { mutableStateOf(page.chat.title) }
  var refused by rememberSaveable { mutableStateOf(false) }
  val check = ChatTitle.check(typed)
  val error = if (refused) check.refusal() else null
  val focus = remember { FocusRequester() }
  LaunchedEffect(focus) { focus.requestFocus() }
  val submit = {
    refused = check !is ChatTitleCheck.Valid
    if (!refused) onRename(typed)
  }
  GlorianaSheet(onDismiss, dismissible = !prompt.saving) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s12)) {
      Text(stringResource(Res.string.rename_chat), style = type.headlineSmall, color = colors.text)
      Text(
        if (page.canGoOn) {
          stringResource(Res.string.rename_chat_line, page.name)
        } else {
          stringResource(Res.string.rename_chat_line_kept)
        },
        style = type.bodyMedium,
        color = colors.textMuted,
      )
      prompt.failure?.let { RenameFailureCard(it) }
      LabelledField(stringResource(Res.string.rename_chat_field)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
          GlorianaTextField(
            typed,
            {
              typed = ChatTitle.oneLine(it)
              refused = false
            },
            Modifier.fillMaxWidth().focusRequester(focus),
            enabled = !prompt.saving,
            error = error,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            selectAll = true,
            answer = PageAnswer.AtOnce,
          )
          FieldNote(lengthHint(check), error, Modifier.align(Alignment.End))
        }
      }
      RenameButtons(prompt.saving, submit, onDismiss)
    }
  }
}

@Composable
private fun ChatTitleCheck.refusal(): String? = when (this) {
  is ChatTitleCheck.Valid -> null
  ChatTitleCheck.Empty -> stringResource(Res.string.rename_chat_empty)
  is ChatTitleCheck.TooLong -> stringResource(Res.string.rename_chat_too_long, CHAT_TITLE_MAX_LENGTH)
}

@Composable
private fun lengthHint(check: ChatTitleCheck): AnnotatedString {
  val count = stringResource(Res.string.rename_chat_count, check.length, CHAT_TITLE_MAX_LENGTH)
  if (check !is ChatTitleCheck.TooLong) return AnnotatedString(count)
  val danger = GlorianaTheme.colors.dangerText
  return buildAnnotatedString { withStyle(SpanStyle(color = danger)) { append(count) } }
}

@Composable
private fun RenameFailureCard(failure: RenameFailure) {
  val text = when (failure) {
    RenameFailure.StorageFull -> boldThenPlain(
      stringResource(Res.string.rename_chat_storage_full),
      stringResource(Res.string.rename_chat_storage_full_detail),
    )
    RenameFailure.Failed -> boldThenPlain(
      stringResource(Res.string.rename_chat_failed),
      stringResource(Res.string.rename_chat_failed_detail),
    )
  }
  NoteCard { NoteLine(text) }
}

@Composable
private fun RenameButtons(saving: Boolean, onRename: () -> Unit, onCancel: () -> Unit) {
  val stacked = GlorianaTheme.widthClass.sheetStyle == SheetStyle.BottomSheet
  SheetButtons(Modifier.padding(top = GlorianaTheme.spacing.s12)) { button ->
    val rename = @Composable {
      GlorianaButton(
        stringResource(if (saving) Res.string.renaming else Res.string.rename),
        onRename,
        button,
        kind = ButtonKind.Primary,
        icon = Res.drawable.ic_check_20,
        enabled = !saving,
      )
    }
    val cancel = @Composable {
      GlorianaButton(stringResource(Res.string.cancel), onCancel, button, kind = ButtonKind.Ghost, enabled = !saving)
    }
    if (stacked) {
      rename()
      cancel()
    } else {
      cancel()
      rename()
    }
  }
}
