package dev.marzahn.gloriana.ui.janitor.signin

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult

interface JanitorSignInWebViewHost {
  val isSupported: Boolean

  @Composable
  fun Content(
    loginUrl: String,
    apiBaseUrl: String,
    attempt: Int,
    onResult: (JanitorSignInResult) -> Unit,
    modifier: Modifier,
  )
}

object UnsupportedJanitorSignInWebViewHost : JanitorSignInWebViewHost {
  override val isSupported: Boolean = false

  @Composable
  override fun Content(
    loginUrl: String,
    apiBaseUrl: String,
    attempt: Int,
    onResult: (JanitorSignInResult) -> Unit,
    modifier: Modifier,
  ) = Unit
}
