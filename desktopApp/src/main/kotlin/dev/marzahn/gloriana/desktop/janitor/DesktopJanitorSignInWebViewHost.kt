package dev.marzahn.gloriana.desktop.janitor

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInWebViewHost

internal class DesktopJanitorSignInWebViewHost(
  private val runner: DesktopJanitorSignInRunner,
) : JanitorSignInWebViewHost {
  override val isSupported: Boolean = true

  @Composable
  override fun Content(
    loginUrl: String,
    apiBaseUrl: String,
    attempt: Int,
    onResult: (JanitorSignInResult) -> Unit,
    modifier: Modifier,
  ) {
    val latestOnResult by rememberUpdatedState(onResult)

    LaunchedEffect(loginUrl, apiBaseUrl, attempt) {
      latestOnResult(runner.run(loginUrl, apiBaseUrl))
    }

    Box(modifier = modifier)
  }
}
