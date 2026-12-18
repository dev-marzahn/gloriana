package dev.marzahn.gloriana.ui.chats

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_override_not_saved
import dev.marzahn.gloriana.ui.resources.chat_override_not_saved_full
import dev.marzahn.gloriana.ui.resources.chat_scripts_not_saved
import dev.marzahn.gloriana.ui.resources.chat_scripts_not_saved_full
import dev.marzahn.gloriana.ui.resources.edit_not_saved_detail
import dev.marzahn.gloriana.ui.resources.edit_not_saved_full_detail
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_undo_20
import dev.marzahn.gloriana.ui.resources.improve_writing_done
import dev.marzahn.gloriana.ui.resources.improve_writing_no_connection
import dev.marzahn.gloriana.ui.resources.improve_writing_no_connection_detail
import dev.marzahn.gloriana.ui.resources.improve_writing_open_settings
import dev.marzahn.gloriana.ui.resources.improve_writing_undo_detail
import dev.marzahn.gloriana.ui.resources.many_not_deleted
import dev.marzahn.gloriana.ui.resources.many_not_deleted_full
import dev.marzahn.gloriana.ui.resources.many_not_hidden
import dev.marzahn.gloriana.ui.resources.many_not_hidden_full
import dev.marzahn.gloriana.ui.resources.many_not_unhidden
import dev.marzahn.gloriana.ui.resources.many_not_unhidden_full
import dev.marzahn.gloriana.ui.resources.messages_recalled
import dev.marzahn.gloriana.ui.resources.not_deleted
import dev.marzahn.gloriana.ui.resources.not_deleted_full
import dev.marzahn.gloriana.ui.resources.not_done_detail
import dev.marzahn.gloriana.ui.resources.not_done_full_detail
import dev.marzahn.gloriana.ui.resources.not_edited
import dev.marzahn.gloriana.ui.resources.not_edited_full
import dev.marzahn.gloriana.ui.resources.not_forked
import dev.marzahn.gloriana.ui.resources.not_forked_full
import dev.marzahn.gloriana.ui.resources.not_forked_full_detail
import dev.marzahn.gloriana.ui.resources.not_hidden
import dev.marzahn.gloriana.ui.resources.not_hidden_full
import dev.marzahn.gloriana.ui.resources.not_put_back
import dev.marzahn.gloriana.ui.resources.not_put_back_full
import dev.marzahn.gloriana.ui.resources.not_recalled
import dev.marzahn.gloriana.ui.resources.not_recalled_full
import dev.marzahn.gloriana.ui.resources.not_redrawn
import dev.marzahn.gloriana.ui.resources.not_redrawn_full
import dev.marzahn.gloriana.ui.resources.not_unhidden
import dev.marzahn.gloriana.ui.resources.not_unhidden_full
import dev.marzahn.gloriana.ui.resources.recall_took_reply
import dev.marzahn.gloriana.ui.resources.recall_undo_detail
import dev.marzahn.gloriana.ui.resources.swipe_not_switched
import dev.marzahn.gloriana.ui.resources.swipe_not_switched_full
import dev.marzahn.gloriana.ui.resources.two_sentences
import dev.marzahn.gloriana.ui.resources.undo
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private class Subject(val one: StringResource, val oneFull: StringResource) {
  @Composable
  fun text(full: Boolean): String = stringResource(if (full) oneFull else one)
}

private class ManySubject(val one: Subject, val many: PluralStringResource, val manyFull: PluralStringResource) {
  @Composable
  fun text(count: Int, full: Boolean): String = when (count) {
    1 -> one.text(full)
    else -> pluralStringResource(if (full) manyFull else many, count, count)
  }
}

private val Hidden = ManySubject(
  Subject(Res.string.not_hidden, Res.string.not_hidden_full),
  Res.plurals.many_not_hidden,
  Res.plurals.many_not_hidden_full,
)
private val Unhidden = ManySubject(
  Subject(Res.string.not_unhidden, Res.string.not_unhidden_full),
  Res.plurals.many_not_unhidden,
  Res.plurals.many_not_unhidden_full,
)
private val Deleted = ManySubject(
  Subject(Res.string.not_deleted, Res.string.not_deleted_full),
  Res.plurals.many_not_deleted,
  Res.plurals.many_not_deleted_full,
)

@Composable
private fun MessageWrite.subject(full: Boolean): String = when (this) {
  is MessageWrite.Edit -> Subject(Res.string.not_edited, Res.string.not_edited_full).text(full)
  is MessageWrite.Hide -> (if (hidden) Hidden else Unhidden).text(ids.size, full)
  is MessageWrite.Delete -> Deleted.text(ids.size, full)
  is MessageWrite.Recall -> Subject(Res.string.not_recalled, Res.string.not_recalled_full).text(full)
  is MessageWrite.Fork -> Subject(Res.string.not_forked, Res.string.not_forked_full).text(full)
  is MessageWrite.PutBack -> Subject(Res.string.not_put_back, Res.string.not_put_back_full).text(full)
  is MessageWrite.SwitchSwipe -> Subject(Res.string.swipe_not_switched, Res.string.swipe_not_switched_full).text(full)
  is MessageWrite.DrawAs -> Subject(Res.string.not_redrawn, Res.string.not_redrawn_full).text(full)
  is MessageWrite.ChatTierOverride ->
    Subject(Res.string.chat_override_not_saved, Res.string.chat_override_not_saved_full).text(full)
  is MessageWrite.ChatScriptsAllowed ->
    Subject(Res.string.chat_scripts_not_saved, Res.string.chat_scripts_not_saved_full).text(full)
}

private fun MessageWrite.detail(full: Boolean): StringResource = when {
  this is MessageWrite.Edit && full -> Res.string.edit_not_saved_full_detail
  this is MessageWrite.Edit -> Res.string.edit_not_saved_detail
  this is MessageWrite.Fork && full -> Res.string.not_forked_full_detail
  full -> Res.string.not_done_full_detail
  else -> Res.string.not_done_detail
}

@Composable
internal fun NotDoneNote(note: ChatNote.NotDone, onDismiss: () -> Unit, onRetry: () -> Unit) {
  NoteCard(onDismiss = onDismiss) {
    NoteLine(boldThenPlain(note.write.subject(note.storageFull), stringResource(note.write.detail(note.storageFull))))
    if (note.write !is MessageWrite.Edit) RetryButton(onRetry)
  }
}

@Composable
internal fun ImpersonateFailedNote(
  note: ChatNote.ImpersonateFailed,
  onDismiss: () -> Unit,
  onRetry: () -> Unit,
) {
  val copy = failureCopy(note.failure, note.connection, hadText = false, FailedRequest.Impersonate)
  NoteCard(onDismiss = onDismiss) {
    FailureWords(copy)
    RetryButton(onRetry)
  }
}

@Composable
internal fun RecallUndoBox(box: RecallBox, onUndo: () -> Unit, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val headline = pluralStringResource(Res.plurals.messages_recalled, box.count, box.count)
  val undoLine = pluralStringResource(Res.plurals.recall_undo_detail, box.count)
  val detail = if (box.tookReply) {
    stringResource(Res.string.two_sentences, undoLine, stringResource(Res.string.recall_took_reply))
  } else {
    undoLine
  }
  InfoCard(Res.drawable.ic_undo_20, modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
    Text(boldThenPlain(headline, detail), style = GlorianaTheme.type.material.bodyMedium, color = colors.textMuted)
    GlorianaButton(stringResource(Res.string.undo), onUndo, kind = ButtonKind.Secondary, icon = Res.drawable.ic_undo_20)
  }
}

@Composable
internal fun ImproveWritingUndoBox(onUndo: () -> Unit, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val headline = stringResource(Res.string.improve_writing_done)
  val detail = stringResource(Res.string.improve_writing_undo_detail)
  InfoCard(Res.drawable.ic_undo_20, modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
    Text(boldThenPlain(headline, detail), style = GlorianaTheme.type.material.bodyMedium, color = colors.textMuted)
    GlorianaButton(stringResource(Res.string.undo), onUndo, kind = ButtonKind.Secondary, icon = Res.drawable.ic_undo_20)
  }
}

@Composable
internal fun ImproveWritingFailedNote(
  note: ChatNote.ImproveWritingFailed,
  page: ChatPage,
  onDismiss: () -> Unit,
  onRetry: () -> Unit,
  onOpenConnection: (Uuid) -> Unit,
  onOpenLog: (Uuid) -> Unit,
) {
  val copy = failureCopy(note.failure, note.connection, hadText = false, FailedRequest.ImproveWriting)
  NoteCard(onDismiss = onDismiss) {
    FailureWords(copy)
    FailureActions(
      copy,
      page,
      FailureRetry(offered = true, onRetry = onRetry),
      FailureActionTargets(note.connection.id, note.logId, onOpenConnection, onOpenLog),
    )
  }
}

@Composable
internal fun ImproveWritingNoConnectionNote(onDismiss: () -> Unit, onOpenSettings: () -> Unit) {
  NoteCard(onDismiss = onDismiss) {
    NoteLine(
      boldThenPlain(
        stringResource(Res.string.improve_writing_no_connection),
        stringResource(Res.string.improve_writing_no_connection_detail),
      ),
    )
    GlorianaButton(
      stringResource(Res.string.improve_writing_open_settings),
      onOpenSettings,
      icon = Res.drawable.ic_arrow_forward_20,
    )
  }
}
