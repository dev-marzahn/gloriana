package dev.marzahn.gloriana.ui.janitor.signin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.ui.components.BackButton
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.InfoBox
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.RetryNote
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.connections.UnlockPromptSheet
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.ic_info_20
import dev.marzahn.gloriana.ui.resources.ic_lock_20
import dev.marzahn.gloriana.ui.resources.ic_login_20
import dev.marzahn.gloriana.ui.resources.janitor_title
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_again
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_host
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_info
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_keep_failed
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_keep_failed_detail
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_keychain_failed
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_keychain_failed_detail
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_keys_unreadable
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_keys_unreadable_detail
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_load_failed
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_load_failed_detail
import dev.marzahn.gloriana.ui.resources.janitor_sign_in_title
import dev.marzahn.gloriana.ui.resources.janitor_signed_in_notice
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private val HostLockIconSize = 18.dp
private val DialogMaxWidth = 560.dp
private val DialogMinHeight = 520.dp
private val DialogMaxHeight = 720.dp

@Composable
fun JanitorSignInScreen(
  onClose: () -> Unit,
  onSignedIn: () -> Unit,
  onNeedsPassphrase: () -> Unit,
  viewModel: JanitorSignInViewModel = koinViewModel(),
  webViewHost: JanitorSignInWebViewHost = koinInject(),
  messages: AppMessages = koinInject(),
) {
  val state by viewModel.state.collectAsState()
  val signedInNotice = stringResource(Res.string.janitor_signed_in_notice)
  val latestOnSignedIn by rememberUpdatedState(onSignedIn)
  val latestOnNeedsPassphrase by rememberUpdatedState(onNeedsPassphrase)

  LaunchedEffect(state.phase) {
    if (state.phase == JanitorSignInPhase.SignedIn) {
      messages.show(AppMessage(signedInNotice))
      latestOnSignedIn()
    }
  }

  LaunchedEffect(state.needsPassphrase) {
    if (state.needsPassphrase) {
      viewModel.onPassphraseHandled()
      latestOnNeedsPassphrase()
    }
  }

  JanitorSignInContent(
    state = state,
    webViewHost = webViewHost,
    onClose = onClose,
    onWebViewResult = viewModel::onWebViewResult,
    onRetry = viewModel::onRetry,
  )

  state.unlockPrompt?.let { prompt ->
    UnlockPromptSheet(prompt, viewModel::onUnlockIntent)
  }
}

@Composable
fun JanitorSignInContent(
  state: JanitorSignInState,
  webViewHost: JanitorSignInWebViewHost,
  onClose: () -> Unit,
  onWebViewResult: (JanitorSignInResult) -> Unit,
  onRetry: () -> Unit,
) {
  val compact = GlorianaTheme.widthClass == WidthClass.Compact
  if (compact) {
    CompactSignInBody(state, webViewHost, onClose, onWebViewResult, onRetry)
  } else {
    Dialog(
      onDismissRequest = onClose,
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      Surface(
        modifier = Modifier
          .widthIn(max = DialogMaxWidth)
          .heightIn(min = DialogMinHeight, max = DialogMaxHeight)
          .fillMaxWidth()
          .padding(GlorianaTheme.spacing.s24),
        shape = GlorianaTheme.shapes.panel,
        color = GlorianaTheme.colors.raised,
      ) {
        DialogSignInBody(state, webViewHost, onClose, onWebViewResult, onRetry)
      }
    }
  }
}

@Composable
private fun CompactSignInBody(
  state: JanitorSignInState,
  webViewHost: JanitorSignInWebViewHost,
  onClose: () -> Unit,
  onWebViewResult: (JanitorSignInResult) -> Unit,
  onRetry: () -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(GlorianaTheme.colors.canvas)
      .statusBarsPadding()
      .navigationBarsPadding()
      .displayCutoutPadding()
      .padding(GlorianaTheme.gutter),
    verticalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    BackButton(stringResource(Res.string.janitor_title), onClose)
    Text(
      stringResource(Res.string.janitor_sign_in_title),
      style = GlorianaTheme.type.material.headlineLarge,
      color = GlorianaTheme.colors.text,
    )
    SignInHeaderAndBody(state, webViewHost, onWebViewResult, onRetry, Modifier.weight(1f))
  }
}

@Composable
private fun DialogSignInBody(
  state: JanitorSignInState,
  webViewHost: JanitorSignInWebViewHost,
  onClose: () -> Unit,
  onWebViewResult: (JanitorSignInResult) -> Unit,
  onRetry: () -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(spacing.s24),
    verticalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        stringResource(Res.string.janitor_sign_in_title),
        style = GlorianaTheme.type.material.headlineSmall,
        color = GlorianaTheme.colors.text,
      )
      Spacer(Modifier.weight(1f))
      GlorianaIconButton(
        icon = Res.drawable.ic_close,
        contentDescription = stringResource(Res.string.close),
        onClick = onClose,
      )
    }
    SignInHeaderAndBody(state, webViewHost, onWebViewResult, onRetry, Modifier.weight(1f))
  }
}

@Composable
private fun SignInHeaderAndBody(
  state: JanitorSignInState,
  webViewHost: JanitorSignInWebViewHost,
  onWebViewResult: (JanitorSignInResult) -> Unit,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val spacing = GlorianaTheme.spacing
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
      Icon(
        painter = painterResource(Res.drawable.ic_lock_20),
        contentDescription = null,
        modifier = Modifier.size(HostLockIconSize),
        tint = GlorianaTheme.colors.textMuted,
      )
      Text(
        stringResource(Res.string.janitor_sign_in_host),
        style = GlorianaTheme.type.material.bodyMedium,
        color = GlorianaTheme.colors.textMuted,
      )
    }
    InfoBox(Res.drawable.ic_info_20, Res.string.janitor_sign_in_info)
    SignInPhaseBody(
      state = state,
      webViewHost = webViewHost,
      onWebViewResult = onWebViewResult,
      onRetry = onRetry,
      modifier = Modifier.weight(1f).fillMaxWidth(),
    )
  }
}

@Composable
private fun SignInPhaseBody(
  state: JanitorSignInState,
  webViewHost: JanitorSignInWebViewHost,
  onWebViewResult: (JanitorSignInResult) -> Unit,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier) {
    when (state.phase) {
      JanitorSignInPhase.WebView, JanitorSignInPhase.SignedIn -> {
        val loginUrl = state.loginUrl
        val apiBaseUrl = state.apiBaseUrl
        if (loginUrl != null && apiBaseUrl != null && webViewHost.isSupported) {
          webViewHost.Content(
            loginUrl = loginUrl,
            apiBaseUrl = apiBaseUrl,
            attempt = state.attempt,
            onResult = onWebViewResult,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          SignInLoadFailedNote(onRetry)
        }
      }
      JanitorSignInPhase.LoadFailed -> SignInLoadFailedNote(onRetry)
      JanitorSignInPhase.KeepFailed -> SignInAgainNote(
        headline = Res.string.janitor_sign_in_keep_failed,
        detail = Res.string.janitor_sign_in_keep_failed_detail,
        onRetry = onRetry,
      )
      JanitorSignInPhase.KeychainUnavailable -> SignInAgainNote(
        headline = Res.string.janitor_sign_in_keychain_failed,
        detail = Res.string.janitor_sign_in_keychain_failed_detail,
        onRetry = onRetry,
      )
      JanitorSignInPhase.KeysUnreadable -> NoteCard {
        NoteLine(
          boldThenPlain(
            stringResource(Res.string.janitor_sign_in_keys_unreadable),
            stringResource(Res.string.janitor_sign_in_keys_unreadable_detail),
          ),
        )
      }
    }
  }
}

@Composable
private fun SignInLoadFailedNote(onRetry: () -> Unit) {
  RetryNote(
    headline = stringResource(Res.string.janitor_sign_in_load_failed),
    detail = Res.string.janitor_sign_in_load_failed_detail,
    onRetry = onRetry,
  )
}

@Composable
private fun SignInAgainNote(
  headline: StringResource,
  detail: StringResource,
  onRetry: () -> Unit,
) {
  NoteCard {
    NoteLine(boldThenPlain(stringResource(headline), stringResource(detail)))
    GlorianaButton(
      label = stringResource(Res.string.janitor_sign_in_again),
      onClick = onRetry,
      kind = ButtonKind.Secondary,
      icon = Res.drawable.ic_login_20,
    )
  }
}
