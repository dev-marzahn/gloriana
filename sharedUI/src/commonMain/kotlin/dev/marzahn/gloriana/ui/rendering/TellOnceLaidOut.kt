package dev.marzahn.gloriana.ui.rendering

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos

@Composable
internal fun TellOnceLaidOut(onLaidOut: () -> Unit) {
  val tell by rememberUpdatedState(onLaidOut)
  LaunchedEffect(Unit) {
    withFrameNanos {}
    tell()
  }
}
