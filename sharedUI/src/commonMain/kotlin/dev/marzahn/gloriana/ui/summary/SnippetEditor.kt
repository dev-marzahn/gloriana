package dev.marzahn.gloriana.ui.summary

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
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.marzahn.gloriana.ui.chats.keyboardAndPointerFirst
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.FieldHintGap
import dev.marzahn.gloriana.ui.components.FieldNote
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.KeptInViewWhileFocused
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.commandKeyIsMeta
import dev.marzahn.gloriana.ui.components.isCommandPressed
import dev.marzahn.gloriana.ui.components.isPress
import dev.marzahn.gloriana.ui.components.onceLaidOut
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.edit_hint_save_ctrl
import dev.marzahn.gloriana.ui.resources.edit_hint_save_meta
import dev.marzahn.gloriana.ui.resources.edit_not_saved_detail
import dev.marzahn.gloriana.ui.resources.edit_not_saved_full_detail
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.saving
import dev.marzahn.gloriana.ui.resources.summary_edit_empty
import dev.marzahn.gloriana.ui.resources.summary_not_saved
import dev.marzahn.gloriana.ui.resources.summary_not_saved_gone
import dev.marzahn.gloriana.ui.resources.summary_not_saved_gone_detail
import dev.marzahn.gloriana.ui.resources.summary_not_saved_storage
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SnippetEditor(edit: SnippetEdit, onIntent: (SummaryIntent) -> Unit) {
  val spacing = GlorianaTheme.spacing
  val field = remember(edit.snippetId) { FocusRequester() }
  val outside = remember(edit.snippetId) { FocusRequester() }
  NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = !edit.saving,
    onBackCompleted = { onIntent(SummaryIntent.CancelEdit) },
  )
  KeptInViewWhileFocused(Modifier.fillMaxWidth()) {
    Column(
      Modifier
        .fillMaxWidth()
        .onceLaidOut(edit.snippetId) { field.requestFocus() }
        .focusRequester(outside)
        .focusable()
        .onKeyEvent { event -> event.isPress(Key.Escape).also { if (it) onIntent(SummaryIntent.CancelEdit) } },
      verticalArrangement = Arrangement.spacedBy(spacing.s8),
      horizontalAlignment = Alignment.End,
    ) {
      val emptyError = stringResource(Res.string.summary_edit_empty).takeIf { edit.emptyError && edit.typed.isBlank() }
      Column(verticalArrangement = Arrangement.spacedBy(FieldHintGap)) {
        SnippetEditField(edit, emptyError, field, outside, onIntent)
        if (emptyError != null) FieldNote(hint = null, error = emptyError, modifier = Modifier.fillMaxWidth())
      }
      if (edit.gone) {
        NoteCard {
          NoteLine(
            boldThenPlain(
              stringResource(Res.string.summary_not_saved_gone),
              stringResource(Res.string.summary_not_saved_gone_detail),
            ),
          )
        }
      } else {
        edit.saveError?.let { SnippetNotSavedNote(it) }
      }
      SnippetEditButtons(edit.saving, canSave = edit.changed && !edit.gone, onIntent)
      if (keyboardAndPointerFirst) {
        val hintRes = if (commandKeyIsMeta) Res.string.edit_hint_save_meta else Res.string.edit_hint_save_ctrl
        Text(
          stringResource(hintRes),
          style = GlorianaTheme.type.material.labelSmall,
          color = GlorianaTheme.colors.textSubtle,
        )
      }
    }
  }
}

@Composable
private fun SnippetEditField(
  edit: SnippetEdit,
  emptyError: String?,
  field: FocusRequester,
  outside: FocusRequester,
  onIntent: (SummaryIntent) -> Unit,
) {
  val bodySize = GlorianaTheme.type.material.bodyMedium.fontSize
  GlorianaTextField(
    value = edit.typed,
    onValueChange = { onIntent(SummaryIntent.TypeEdit(it)) },
    modifier = Modifier
      .fillMaxWidth()
      .focusRequester(field)
      .onPreviewKeyEvent { event ->
        when {
          event.isPress(Key.Enter) && event.isCommandPressed -> true.also { onIntent(SummaryIntent.SaveEdit) }
          event.isPress(Key.Escape) -> true.also { outside.requestFocus() }
          else -> false
        }
      },
    enabled = !edit.saving,
    error = emptyError,
    singleLine = false,
    maxLines = Int.MAX_VALUE,
    textStyle = GlorianaTheme.type.reading.copy(fontSize = bodySize),
  )
}

@Composable
private fun SnippetEditButtons(saving: Boolean, canSave: Boolean, onIntent: (SummaryIntent) -> Unit) {
  Row(horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    GlorianaButton(
      stringResource(Res.string.cancel),
      { onIntent(SummaryIntent.CancelEdit) },
      kind = ButtonKind.Ghost,
      enabled = !saving,
    )
    GlorianaButton(
      stringResource(if (saving) Res.string.saving else Res.string.save),
      { onIntent(SummaryIntent.SaveEdit) },
      kind = ButtonKind.Primary,
      icon = Res.drawable.ic_check_20,
      enabled = canSave && !saving,
      running = saving,
    )
  }
}

@Composable
private fun SnippetNotSavedNote(failure: SaveFailure) {
  val (headlineRes, detailRes) = when (failure) {
    SaveFailure.Storage -> Res.string.summary_not_saved_storage to Res.string.edit_not_saved_full_detail
    SaveFailure.Other -> Res.string.summary_not_saved to Res.string.edit_not_saved_detail
  }
  NoteCard { NoteLine(boldThenPlain(stringResource(headlineRes), stringResource(detailRes))) }
}
