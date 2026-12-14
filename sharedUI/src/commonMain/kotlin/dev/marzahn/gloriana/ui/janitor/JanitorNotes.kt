package dev.marzahn.gloriana.ui.janitor

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_login_20
import dev.marzahn.gloriana.ui.resources.janitor_error_host
import dev.marzahn.gloriana.ui.resources.janitor_error_host_detail
import dev.marzahn.gloriana.ui.resources.janitor_error_keychain
import dev.marzahn.gloriana.ui.resources.janitor_error_keychain_detail
import dev.marzahn.gloriana.ui.resources.janitor_error_keys_unreadable
import dev.marzahn.gloriana.ui.resources.janitor_error_keys_unreadable_detail
import dev.marzahn.gloriana.ui.resources.janitor_error_more
import dev.marzahn.gloriana.ui.resources.janitor_error_more_detail
import dev.marzahn.gloriana.ui.resources.janitor_error_offline
import dev.marzahn.gloriana.ui.resources.janitor_error_offline_detail
import dev.marzahn.gloriana.ui.resources.janitor_error_unreadable
import dev.marzahn.gloriana.ui.resources.janitor_error_unreadable_detail
import dev.marzahn.gloriana.ui.resources.janitor_first_page_end
import dev.marzahn.gloriana.ui.resources.janitor_import_failed_host
import dev.marzahn.gloriana.ui.resources.janitor_import_failed_offline
import dev.marzahn.gloriana.ui.resources.janitor_import_failed_save
import dev.marzahn.gloriana.ui.resources.janitor_import_failed_storage
import dev.marzahn.gloriana.ui.resources.janitor_import_failed_title
import dev.marzahn.gloriana.ui.resources.janitor_import_failed_unreadable
import dev.marzahn.gloriana.ui.resources.janitor_session_ended_box
import dev.marzahn.gloriana.ui.resources.janitor_sign_in
import dev.marzahn.gloriana.ui.resources.janitor_signed_out_box
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun JanitorSignInBox(
  text: String,
  onSignIn: () -> Unit,
  modifier: Modifier = Modifier,
) {
  InfoCard(Res.drawable.ic_login_20, modifier) {
    Text(text, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
    GlorianaButton(
      stringResource(Res.string.janitor_sign_in),
      onSignIn,
      kind = ButtonKind.Secondary,
      icon = Res.drawable.ic_login_20,
    )
  }
}

@Composable
internal fun JanitorSignedOutBanner(
  sessionEnded: Boolean,
  onSignIn: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val textRes = if (sessionEnded) Res.string.janitor_session_ended_box else Res.string.janitor_signed_out_box
  JanitorSignInBox(stringResource(textRes), onSignIn, modifier)
}

@Composable
internal fun JanitorFirstPageEndBanner(
  listLabel: String,
  onSignIn: () -> Unit,
  modifier: Modifier = Modifier,
) {
  JanitorSignInBox(stringResource(Res.string.janitor_first_page_end, listLabel), onSignIn, modifier)
}

@Composable
internal fun JanitorPageErrorNote(
  error: JanitorPageError,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  when (error) {
    JanitorNetworkError.Offline -> RetryNote(
      stringResource(Res.string.janitor_error_offline),
      Res.string.janitor_error_offline_detail,
      modifier,
      onRetry,
    )
    is JanitorNetworkError.HostError -> RetryNote(
      stringResource(Res.string.janitor_error_host, error.status),
      Res.string.janitor_error_host_detail,
      modifier,
      onRetry,
    )
    JanitorNetworkError.Unreadable -> RetryNote(
      stringResource(Res.string.janitor_error_unreadable),
      Res.string.janitor_error_unreadable_detail,
      modifier,
      onRetry,
    )
    JanitorPageError.KeychainUnavailable -> RetryNote(
      stringResource(Res.string.janitor_error_keychain),
      Res.string.janitor_error_keychain_detail,
      modifier,
      onRetry,
    )
    JanitorPageError.KeysUnreadable -> NoteCard(modifier) {
      NoteLine(
        boldThenPlain(
          stringResource(Res.string.janitor_error_keys_unreadable),
          stringResource(Res.string.janitor_error_keys_unreadable_detail),
        ),
      )
    }
  }
}

@Composable
internal fun JanitorMoreErrorNote(
  error: JanitorPageError,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  when (error) {
    JanitorPageError.KeychainUnavailable, JanitorPageError.KeysUnreadable ->
      JanitorPageErrorNote(error, onRetry, modifier)
    is JanitorNetworkError -> RetryNote(
      stringResource(Res.string.janitor_error_more),
      Res.string.janitor_error_more_detail,
      modifier,
      onRetry,
    )
  }
}

@Composable
internal fun JanitorImportErrorNote(
  cardName: String,
  error: JanitorImportError,
  keysUnreadable: Boolean,
  onRetryImport: () -> Unit,
  onSignIn: () -> Unit,
  modifier: Modifier = Modifier,
) {
  when (error) {
    JanitorImportError.NeedsSignIn ->
      JanitorSignedOutBanner(sessionEnded = true, onSignIn = onSignIn, modifier = modifier)
    JanitorImportError.KeysLocked -> Unit
    JanitorImportError.KeysUnavailable -> {
      val pageError = if (keysUnreadable) JanitorPageError.KeysUnreadable else JanitorPageError.KeychainUnavailable
      JanitorPageErrorNote(pageError, onRetry = onRetryImport, modifier = modifier)
    }
    JanitorNetworkError.Offline ->
      ImportFailedNote(cardName, stringResource(Res.string.janitor_import_failed_offline), modifier)
    is JanitorNetworkError.HostError ->
      ImportFailedNote(cardName, stringResource(Res.string.janitor_import_failed_host, error.status), modifier)
    JanitorNetworkError.Unreadable ->
      ImportFailedNote(cardName, stringResource(Res.string.janitor_import_failed_unreadable), modifier)
    JanitorImportError.StorageFull ->
      ImportFailedNote(cardName, stringResource(Res.string.janitor_import_failed_storage), modifier)
    JanitorImportError.CouldNotSave ->
      ImportFailedNote(cardName, stringResource(Res.string.janitor_import_failed_save), modifier)
  }
}

@Composable
private fun ImportFailedNote(cardName: String, detail: String, modifier: Modifier = Modifier) {
  NoteCard(modifier) {
    NoteLine(boldThenPlain(stringResource(Res.string.janitor_import_failed_title, cardName), detail))
  }
}
