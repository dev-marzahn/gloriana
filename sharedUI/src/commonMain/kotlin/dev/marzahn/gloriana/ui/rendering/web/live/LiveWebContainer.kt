package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import dev.marzahn.gloriana.ui.components.rememberClearFocus
import dev.marzahn.gloriana.ui.rendering.web.LiveReveal
import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotKey
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.fadeInLayout
import dev.marzahn.gloriana.ui.theme.fadeOutLayout

internal class LiveWebSessionWiring(
  val token: LiveWebToken,
  val coordinator: LiveWebCoordinator,
  val host: LiveWebViewHost,
)

internal enum class LiveActivationStage {
  Loading,
  WaitingForAllowance,
  ReadyWithScripts,
  BlockedOrFailed,
}

@Composable
internal fun GoLiveOnceScriptsRun(live: LiveWebSessionWiring, stage: LiveActivationStage) {
  val awaiting by live.coordinator.awaitingScripts.collectAsState()
  val ownerKey = live.token.ownerKey
  DisposableEffect(live.coordinator, ownerKey) { onDispose { live.coordinator.stopAwaitingScripts(ownerKey) } }
  val request = awaiting?.takeIf { it.owner == ownerKey } ?: return
  SideEffect(stage, request) {
    when {
      !live.host.isSupported || stage == LiveActivationStage.BlockedOrFailed ->
        live.coordinator.stopAwaitingScripts(ownerKey)
      stage == LiveActivationStage.ReadyWithScripts -> live.coordinator.runIfSaved(request, live.token)
    }
  }
}

@Composable
internal fun rememberLiveWebRequest(
  isLive: Boolean,
  key: SnapshotKey,
  environment: SnapshotEnvironment,
  buildPage: suspend () -> WebPage,
  sections: LiveSections,
  motion: SectionMotion?,
  liveReveal: LiveReveal? = null,
): LiveWebRequest? {
  val latestBuildPage by rememberUpdatedState(buildPage)
  val latestSections = rememberUpdatedState(sections)
  val latestLiveReveal = rememberUpdatedState(liveReveal)
  val input = remember(isLive, key, environment, motion) {
    if (isLive && sections.hasSections) {
      SectionInput(latestSections, SectionToggles.of(motion), latestLiveReveal)
    } else {
      null
    }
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
  val motion = GlorianaTheme.motion
  var heldRequest by remember(token) { mutableStateOf(request) }
  if (request != null) heldRequest = request
  val slotVisible = rememberSlotVisibleUntilFocusLeaves(visible && request != null)
  if (!slotVisible && request == null) heldRequest = null
  val content: @Composable () -> Unit = {
    heldRequest?.let { current ->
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
  if (reducedMotion) {
    if (slotVisible) content()
  } else {
    AnimatedVisibility(
      visible = slotVisible,
      enter = motion.fadeInLayout(),
      exit = motion.fadeOutLayout(),
    ) {
      content()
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
      .onGloballyPositioned { coords ->
        val visible = coords.boundsInWindow(clipBounds = true)
        scrolledAway = coords.size.height > 0 && !LiveViewport.isVisible(visible.top, visible.bottom)
      },
  ) {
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

@Composable
private fun rememberSlotVisibleUntilFocusLeaves(visible: Boolean): Boolean {
  val clearFocus = rememberClearFocus()
  var slotVisible by remember { mutableStateOf(visible) }
  LaunchedEffect(visible) {
    if (!visible && slotVisible) {
      clearFocus()
      withFrameNanos {}
    }
    slotVisible = visible
  }
  return slotVisible
}
