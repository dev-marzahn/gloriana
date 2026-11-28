package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.files.exportNote
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.background_refused
import dev.marzahn.gloriana.ui.resources.character_deleted_box
import dev.marzahn.gloriana.ui.resources.delete_chat_failed
import dev.marzahn.gloriana.ui.resources.delete_chat_failed_detail
import dev.marzahn.gloriana.ui.resources.export_again
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_file_save_20
import dev.marzahn.gloriana.ui.resources.ic_hub_20
import dev.marzahn.gloriana.ui.resources.ic_person_off
import dev.marzahn.gloriana.ui.resources.ic_refresh_20
import dev.marzahn.gloriana.ui.resources.ic_warning
import dev.marzahn.gloriana.ui.resources.no_connection_box
import dev.marzahn.gloriana.ui.resources.open_connection
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.send_failed
import dev.marzahn.gloriana.ui.resources.send_failed_detail
import dev.marzahn.gloriana.ui.resources.send_keys_missing
import dev.marzahn.gloriana.ui.resources.send_keys_missing_detail
import dev.marzahn.gloriana.ui.resources.send_keys_unreadable
import dev.marzahn.gloriana.ui.resources.send_keys_unreadable_detail
import dev.marzahn.gloriana.ui.resources.send_storage_full
import dev.marzahn.gloriana.ui.resources.send_storage_full_detail
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

class NoteActions(
  val onDismiss: () -> Unit,
  val onOpenConnection: (Uuid) -> Unit,
  val onExportAgain: () -> Unit,
  val onRetryDelete: () -> Unit,
)

@Composable
internal fun ChatNotes(page: ChatPage, note: ChatNote?, actions: NoteActions, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
    if (note != null) ChatNoteCard(note, actions, canAct = !page.writing)
    if (page.backgroundRefused) InfoBox(Res.drawable.ic_warning, Res.string.background_refused)
    if (page.canGoOn && page.chat.connectionId == null) InfoBox(Res.drawable.ic_hub_20, Res.string.no_connection_box)
  }
}

@Composable
internal fun CharacterDeletedBox(modifier: Modifier = Modifier) {
  InfoBox(Res.drawable.ic_person_off, Res.string.character_deleted_box, modifier)
}

@Composable
private fun InfoBox(icon: DrawableResource, text: StringResource, modifier: Modifier = Modifier) {
  InfoCard(icon, modifier) {
    Text(stringResource(text), style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
  }
}

@Composable
private fun ChatNoteCard(note: ChatNote, actions: NoteActions, canAct: Boolean) {
  when (note) {
    is ChatNote.KeysMissing ->
      KeyNote(note.connection, Res.string.send_keys_missing, Res.string.send_keys_missing_detail, actions)
    is ChatNote.KeysUnreadable ->
      KeyNote(note.connection, Res.string.send_keys_unreadable, Res.string.send_keys_unreadable_detail, actions)
    ChatNote.StorageFull -> PlainNote(Res.string.send_storage_full, Res.string.send_storage_full_detail, actions)
    ChatNote.Failed -> PlainNote(Res.string.send_failed, Res.string.send_failed_detail, actions)
    ChatNote.NotDeleted -> PlainNote(Res.string.delete_chat_failed, Res.string.delete_chat_failed_detail, actions) {
      GlorianaButton(
        stringResource(Res.string.retry),
        actions.onRetryDelete,
        icon = Res.drawable.ic_refresh_20,
        enabled = canAct,
      )
    }
    is ChatNote.NotExported -> exportNote(note.export)?.let { text ->
      NoteCard(onDismiss = actions.onDismiss) {
        NoteLine(text)
        GlorianaButton(
          stringResource(Res.string.export_again),
          actions.onExportAgain,
          icon = Res.drawable.ic_file_save_20,
          enabled = canAct,
        )
      }
    }
  }
}

@Composable
private fun PlainNote(
  headline: StringResource,
  detail: StringResource,
  actions: NoteActions,
  action: @Composable () -> Unit = {},
) {
  NoteCard(onDismiss = actions.onDismiss) {
    NoteLine(boldThenPlain(stringResource(headline), stringResource(detail)))
    action()
  }
}

@Composable
private fun KeyNote(connection: Connection, headline: StringResource, detail: StringResource, actions: NoteActions) {
  val name = connection.fields.name
  val text: AnnotatedString = boldThenPlain(stringResource(headline, name), stringResource(detail, name))
  NoteCard(onDismiss = actions.onDismiss) {
    NoteLine(text)
    GlorianaButton(
      stringResource(Res.string.open_connection, name),
      { actions.onOpenConnection(connection.id) },
      icon = Res.drawable.ic_arrow_forward_20,
    )
  }
}
