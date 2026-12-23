package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.commandKeyIsMeta
import dev.marzahn.gloriana.ui.components.isCommandPressed
import dev.marzahn.gloriana.ui.components.onceLaidOut
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.edit_empty
import dev.marzahn.gloriana.ui.resources.edit_hint_save_ctrl
import dev.marzahn.gloriana.ui.resources.edit_hint_save_meta
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.saving
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MessageEditor(edit: MessageEdit, on: (MessageIntent) -> Unit, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  val field = remember(edit.id) { FocusRequester() }
  val outside = remember(edit.id) { FocusRequester() }
  NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = !edit.saving,
    onBackCompleted = { on(MessageIntent.CancelEdit) },
  )
  Column(
    modifier
      .fillMaxWidth()
      .onceLaidOut(edit.id) { field.requestFocus() }
      .focusRequester(outside)
      .focusable()
      .onKeyEvent { event -> event.isPress(Key.Escape).also { if (it) on(MessageIntent.CancelEdit) } },
    verticalArrangement = Arrangement.spacedBy(spacing.s8),
    horizontalAlignment = Alignment.End,
  ) {
    GlorianaTextField(
      value = edit.typed,
      onValueChange = { on(MessageIntent.Typed(it)) },
      modifier = Modifier
        .fillMaxWidth()
        .focusRequester(field)
        .onPreviewKeyEvent { event ->
          when {
            event.isPress(Key.Enter) && event.isCommandPressed -> true.also { on(MessageIntent.SaveEdit) }
            event.isPress(Key.Escape) -> true.also { outside.requestFocus() }
            else -> false
          }
        },
      enabled = !edit.saving,
      error = stringResource(Res.string.edit_empty).takeIf { edit.empty && edit.typed.isBlank() },
      singleLine = false,
      maxLines = Int.MAX_VALUE,
      textStyle = GlorianaTheme.type.message,
    )
    EditButtons(edit.saving, edit.changed, on)
    if (keyboardAndPointerFirst) SaveHint()
  }
}

@Composable
private fun EditButtons(saving: Boolean, changed: Boolean, on: (MessageIntent) -> Unit) {
  Row(horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    GlorianaButton(
      stringResource(Res.string.cancel),
      { on(MessageIntent.CancelEdit) },
      kind = ButtonKind.Ghost,
      enabled = !saving,
    )
    GlorianaButton(
      stringResource(if (saving) Res.string.saving else Res.string.save),
      { on(MessageIntent.SaveEdit) },
      kind = ButtonKind.Primary,
      icon = Res.drawable.ic_check_20,
      enabled = changed && !saving,
      running = saving,
    )
  }
}

@Composable
private fun SaveHint() {
  Text(
    stringResource(if (commandKeyIsMeta) Res.string.edit_hint_save_meta else Res.string.edit_hint_save_ctrl),
    style = GlorianaTheme.type.material.labelSmall,
    color = GlorianaTheme.colors.textSubtle,
  )
}

internal fun KeyEvent.isPress(key: Key): Boolean = type == KeyEventType.KeyDown && this.key == key
