package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import dev.marzahn.gloriana.ui.rendering.blocks.rememberLocalBlockStates
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.live.LiveOwnerKey
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebViewHost

@Composable
internal fun TestTier2SnapshotMessage(
  rendered: RenderedMessage.Rendered,
  style: TextStyle,
  color: Color,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
  liveCoordinator: LiveWebCoordinator,
  liveHost: LiveWebViewHost,
  modifier: Modifier = Modifier,
  contentModifier: Modifier = Modifier,
  display: WebTierDisplay = WebTierDisplay(onRunScripts = {}, blockStates = rememberLocalBlockStates()),
  liveOwnerKey: LiveOwnerKey = LiveOwnerKey.Standalone,
  loadImages: Boolean = false,
) {
  Tier2SnapshotMessage(
    rendered = rendered,
    style = style,
    color = color,
    modifier = modifier,
    contentModifier = contentModifier,
    display = display,
    renderer = renderer,
    cache = cache,
    liveCoordinator = liveCoordinator,
    liveHost = liveHost,
    liveOwnerKey = liveOwnerKey,
    loadImages = loadImages,
  )
}
