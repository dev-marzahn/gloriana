package dev.marzahn.gloriana.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

@Composable
fun OnReselect(destination: Destination, reset: () -> Unit) {
  val navigator = LocalShellNavigator.current
  val latestReset by rememberUpdatedState(reset)
  val unanswered = navigator.unansweredReselect == destination
  LaunchedEffect(navigator, unanswered) {
    if (unanswered) {
      navigator.answerReselect()
      latestReset()
    }
  }
}
