package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.rendering.pipeline.TierOverrideSource
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotKey
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_bolt
import dev.marzahn.gloriana.ui.resources.web_view_footer_live_chat_override_scripts_off
import dev.marzahn.gloriana.ui.resources.web_view_footer_live_chat_override_scripts_running
import dev.marzahn.gloriana.ui.resources.web_view_footer_live_message_override_scripts_off
import dev.marzahn.gloriana.ui.resources.web_view_footer_live_message_override_scripts_running
import dev.marzahn.gloriana.ui.resources.web_view_footer_live_scripts_off
import dev.marzahn.gloriana.ui.resources.web_view_footer_live_scripts_running
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val LiveFooterIconSize = 14.dp

internal class LiveWebSessionWiring(
  val token: LiveWebToken,
  val coordinator: LiveWebCoordinator,
  val host: LiveWebViewHost,
  val onRunScripts: () -> Unit,
)

internal enum class LiveActivationStage {
  Loading,
  WaitingForAllowance,
  ReadyWithScripts,
  BlockedOrFailed,
}

@Composable
internal fun rememberRunScriptsAndGoLive(
  token: LiveWebToken,
  stage: LiveActivationStage,
  liveCoordinator: LiveWebCoordinator,
  liveHost: LiveWebViewHost,
  onRunScripts: () -> Unit,
): () -> Unit {
  val latestOnRunScripts by rememberUpdatedState(onRunScripts)
  var pendingLive by remember(token) { mutableStateOf(false) }

  LaunchedEffect(stage, pendingLive) {
    when {
      pendingLive && stage == LiveActivationStage.ReadyWithScripts -> {
        pendingLive = false
        if (liveHost.isSupported) liveCoordinator.activate(token)
      }
      stage == LiveActivationStage.BlockedOrFailed -> {
        pendingLive = false
      }
    }
  }

  return {
    pendingLive = true
    latestOnRunScripts()
  }
}

@Composable
internal fun rememberLiveWebRequest(
  isLive: Boolean,
  key: SnapshotKey,
  environment: SnapshotEnvironment,
  buildPage: suspend () -> WebPage,
  sections: LiveSections,
): LiveWebRequest? {
  val latestBuildPage by rememberUpdatedState(buildPage)
  val latestSections = rememberUpdatedState(sections)
  val input = remember(isLive, key, environment) {
    if (isLive && sections.hasSections) SectionInput(latestSections) else null
  }
  val liveRequest by produceState<LiveWebRequest?>(null, isLive, key, environment) {
    value = if (isLive) {
      LiveWebRequest(
        page = latestBuildPage(),
        environment = environment,
        javaScriptRequested = key.javaScriptRequested,
        sections = input,
      )
    } else {
      null
    }
  }
  return liveRequest
}

@Composable
internal fun LiveOverlaySlot(
  visible: Boolean,
  reducedMotion: Boolean,
  token: LiveWebToken,
  isActive: Boolean,
  coordinator: LiveWebCoordinator,
  host: LiveWebViewHost,
  request: LiveWebRequest?,
  initialHeightPx: Int,
  onStateChange: (LiveWebState) -> Unit,
  onLinkTap: (String) -> Unit,
  liveState: LiveWebState,
) {
  val standard = GlorianaTheme.motion.standard
  AnimatedVisibility(
    visible = visible,
    enter = if (reducedMotion) EnterTransition.None else fadeIn(standard.tween()),
    exit = if (reducedMotion) ExitTransition.None else fadeOut(standard.tween()),
  ) {
    request?.let { current ->
      LiveWebOverlay(
        token = token,
        isActive = isActive,
        coordinator = coordinator,
        host = host,
        request = current,
        initialHeightPx = initialHeightPx,
        liveState = liveState,
        onStateChange = onStateChange,
        onLinkTap = onLinkTap,
      )
    }
  }
}

private suspend fun staysTrueForAFrame(condition: () -> Boolean): Boolean {
  if (!condition()) return false
  withFrameNanos {}
  return condition()
}

@Composable
internal fun LiveWebOverlay(
  token: LiveWebToken,
  isActive: Boolean,
  coordinator: LiveWebCoordinator,
  host: LiveWebViewHost,
  request: LiveWebRequest,
  initialHeightPx: Int,
  liveState: LiveWebState,
  onStateChange: (LiveWebState) -> Unit,
  onLinkTap: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestStateChange by rememberUpdatedState(onStateChange)
  val shape = GlorianaTheme.shapes.control

  var scrolledAway by remember(token) { mutableStateOf(false) }
  var pageFocused by remember(token) { mutableStateOf(false) }
  val hostShown = rememberHostShownUntilFocusLeaves(isActive, pageFocused)

  DisposableEffect(token, coordinator) {
    onDispose {
      coordinator.deactivate(token)
    }
  }

  LaunchedEffect(scrolledAway, isActive) {
    if (isActive && staysTrueForAFrame { scrolledAway }) coordinator.deactivate(token)
  }

  Box(
    modifier
      .fillMaxWidth()
      .clip(shape)
      .onFocusChanged { focus -> pageFocused = focus.hasFocus }
      .onGloballyPositioned { coords ->
        val visible = coords.boundsInWindow(clipBounds = true)
        scrolledAway = coords.size.height > 0 && !LiveViewport.isVisible(visible.top, visible.bottom)
      },
  ) {
    if (hostShown) {
      val pageShown = liveState is LiveWebState.Active
      val loadingHeight = with(LocalDensity.current) {
        liveHeightPx(initialHeightPx, request.environment.widthPx).toDp()
      }
      host.Content(
        request = request,
        initialHeightPx = initialHeightPx,
        onStateChange = { next ->
          latestStateChange(next)
          if (next is LiveWebState.Failed) {
            coordinator.deactivate(token)
          }
        },
        onLinkTap = onLinkTap,
        modifier = if (pageShown) {
          Modifier.fillMaxWidth()
        } else {
          Modifier.fillMaxWidth().height(loadingHeight).alpha(0f)
        },
      )
    }
  }
}

@Composable
private fun rememberHostShownUntilFocusLeaves(isActive: Boolean, pageFocused: Boolean): Boolean {
  val focusManager = LocalFocusManager.current
  val latestPageFocused by rememberUpdatedState(pageFocused)
  var hostShown by remember { mutableStateOf(isActive) }
  LaunchedEffect(isActive) {
    if (!isActive && latestPageFocused) {
      focusManager.clearFocus(force = true)
      withFrameNanos {}
    }
    hostShown = isActive
  }
  return hostShown
}

@Composable
internal fun LiveWebFooter(
  javaScriptRunning: Boolean,
  overrideSource: TierOverrideSource = TierOverrideSource.None,
) {
  val colors = GlorianaTheme.colors
  val label = stringResource(liveWebFooterLabel(overrideSource, javaScriptRunning))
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
        text = label,
        style = GlorianaTheme.type.material.labelSmall,
        color = colors.accentText,
      )
    }
  }
}

private val LiveWebFooterLabels: Map<Pair<TierOverrideSource, Boolean>, StringResource> = mapOf(
  (TierOverrideSource.None to false) to Res.string.web_view_footer_live_scripts_off,
  (TierOverrideSource.None to true) to Res.string.web_view_footer_live_scripts_running,
  (TierOverrideSource.Message to false) to Res.string.web_view_footer_live_message_override_scripts_off,
  (TierOverrideSource.Message to true) to Res.string.web_view_footer_live_message_override_scripts_running,
  (TierOverrideSource.Chat to false) to Res.string.web_view_footer_live_chat_override_scripts_off,
  (TierOverrideSource.Chat to true) to Res.string.web_view_footer_live_chat_override_scripts_running,
)

internal fun liveWebFooterLabel(overrideSource: TierOverrideSource, javaScriptRunning: Boolean): StringResource =
  LiveWebFooterLabels.getValue(overrideSource to javaScriptRunning)
