package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_bolt
import dev.marzahn.gloriana.ui.resources.web_view_footer_live_scripts_off
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val LiveOutlineWidth = 2.dp
private val LiveFooterIconSize = 14.dp

@Composable
internal fun LiveWebOverlay(
  token: LiveWebToken,
  isActive: Boolean,
  coordinator: LiveWebCoordinator,
  host: LiveWebViewHost,
  request: LiveWebRequest,
  heightPx: Int,
  liveState: LiveWebState,
  onStateChange: (LiveWebState) -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestStateChange by rememberUpdatedState(onStateChange)
  val heightDp = with(LocalDensity.current) { heightPx.toDp() }
  val shape = GlorianaTheme.shapes.control

  DisposableEffect(token, coordinator) {
    onDispose {
      coordinator.deactivate(token)
    }
  }

  Box(
    modifier
      .fillMaxWidth()
      .height(heightDp)
      .clip(shape)
      .border(LiveOutlineWidth, GlorianaTheme.colors.accent, shape)
      .onGloballyPositioned { coords ->
        if (isActive && coords.size.height > 0) {
          val visible = coords.boundsInWindow(clipBounds = true)
          if (!LiveViewport.isVisible(visible.top, visible.bottom)) {
            coordinator.deactivate(token)
          }
        }
      },
  ) {
    if (isActive) {
      val contentAlpha = if (liveState is LiveWebState.Active) 1f else 0f
      host.Content(
        request = request,
        heightPx = heightPx,
        onStateChange = { next ->
          latestStateChange(next)
          if (next is LiveWebState.Failed) {
            coordinator.deactivate(token)
          }
        },
        modifier = Modifier
          .fillMaxWidth()
          .height(heightDp)
          .alpha(contentAlpha),
      )
    }
  }
}

@Composable
internal fun LiveWebFooter() {
  val colors = GlorianaTheme.colors
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
    Row(
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        painter = painterResource(Res.drawable.ic_bolt),
        contentDescription = null,
        modifier = Modifier.size(LiveFooterIconSize),
        tint = colors.accentText,
      )
      Text(
        text = stringResource(Res.string.web_view_footer_live_scripts_off),
        style = GlorianaTheme.type.material.labelSmall,
        color = colors.accentText,
      )
    }
  }
}
