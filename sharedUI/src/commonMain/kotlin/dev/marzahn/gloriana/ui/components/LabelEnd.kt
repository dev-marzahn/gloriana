package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

@Stable
internal class LabelEnd {
  var content: (@Composable () -> Unit)? by mutableStateOf(null)

  @Composable
  fun Shown(modifier: Modifier = Modifier) {
    content?.let { content -> Box(modifier.centeredWithoutGrowingRow()) { content() } }
  }
}

private val LocalLabelEnd = staticCompositionLocalOf<LabelEnd?> { null }

@Composable
internal fun HostingLabelEnd(end: LabelEnd, content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalLabelEnd provides end, content = content)
}

@Composable
internal fun AtLabelEnd(content: @Composable () -> Unit) {
  val end = checkNotNull(LocalLabelEnd.current) { "AtLabelEnd needs a LabelledField or HostingLabelEnd around it" }
  val latest by rememberUpdatedState(content)
  DisposableEffect(end) {
    end.content = { latest() }
    onDispose { end.content = null }
  }
}
