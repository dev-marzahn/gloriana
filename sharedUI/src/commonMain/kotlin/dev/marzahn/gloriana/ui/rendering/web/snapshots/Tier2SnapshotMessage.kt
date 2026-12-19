package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.rendering.blocks.indexWebDetails
import dev.marzahn.gloriana.ui.rendering.web.live.LiveSections
import dev.marzahn.gloriana.ui.resources.details_summary
import dev.marzahn.gloriana.ui.rendering.blocks.rememberLocalBlockStates
import dev.marzahn.gloriana.ui.rendering.links.LocalMessageLinkTap
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.TierOverrideSource
import dev.marzahn.gloriana.ui.rendering.pipeline.sha256Hex
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import dev.marzahn.gloriana.ui.rendering.web.live.AsyncLazy
import dev.marzahn.gloriana.ui.rendering.web.live.LiveActivationStage
import dev.marzahn.gloriana.ui.rendering.web.live.LiveOverlaySlot
import dev.marzahn.gloriana.ui.rendering.web.live.LiveOwnerKey
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebFooter
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebSessionWiring
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebState
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebToken
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.live.rememberLiveWebRequest
import dev.marzahn.gloriana.ui.rendering.web.live.rememberRunScriptsAndGoLive
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.TileLayout
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.TiledSnapshotColumn
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.ic_language
import dev.marzahn.gloriana.ui.resources.ic_play_arrow_20
import dev.marzahn.gloriana.ui.resources.ic_wysiwyg_20
import dev.marzahn.gloriana.ui.resources.render_error_web_view
import dev.marzahn.gloriana.ui.resources.run_scripts_in_chat
import dev.marzahn.gloriana.ui.resources.web_view_footer
import dev.marzahn.gloriana.ui.resources.web_view_footer_chat_override
import dev.marzahn.gloriana.ui.resources.web_view_footer_chat_override_gate_blocked
import dev.marzahn.gloriana.ui.resources.web_view_footer_chat_override_script_waiting
import dev.marzahn.gloriana.ui.resources.web_view_footer_chat_override_scripts_off
import dev.marzahn.gloriana.ui.resources.web_view_footer_gate_blocked
import dev.marzahn.gloriana.ui.resources.web_view_footer_message_override
import dev.marzahn.gloriana.ui.resources.web_view_footer_message_override_gate_blocked
import dev.marzahn.gloriana.ui.resources.web_view_footer_message_override_script_waiting
import dev.marzahn.gloriana.ui.resources.web_view_footer_message_override_scripts_off
import dev.marzahn.gloriana.ui.resources.web_view_footer_script_waiting
import dev.marzahn.gloriana.ui.resources.web_view_footer_scripts_off
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private val DefaultPlaceholderHeight = 120.dp
private val FooterIconSize = 14.dp
private val ErrorIconSize = 16.dp
private val FallbackFontSize = 16.sp

private sealed interface SnapshotUiState {
  data class Loading(val lastKnownHeightPx: Int?) : SnapshotUiState

  data class Ready(val bitmap: SnapshotBitmap) : SnapshotUiState

  data object Failed : SnapshotUiState

  data object Unavailable : SnapshotUiState
}

@Composable
fun Tier2SnapshotMessage(
  rendered: RenderedMessage.Rendered,
  style: TextStyle,
  color: Color,
  loadImages: Boolean,
  modifier: Modifier = Modifier,
  contentModifier: Modifier = Modifier,
  display: WebTierDisplay = WebTierDisplay(onRunScripts = {}, blockStates = rememberLocalBlockStates()),
  renderer: SnapshotRenderer = koinInject(),
  cache: SnapshotCache = koinInject(),
  liveCoordinator: LiveWebCoordinator = koinInject(),
  liveHost: LiveWebViewHost = koinInject(),
  liveOwnerKey: LiveOwnerKey = LiveOwnerKey.Standalone,
) {
  val density = LocalDensity.current
  val colors = GlorianaTheme.colors
  val dark = GlorianaTheme.dark
  val fontSize = if (style.fontSize.isSpecified) style.fontSize else FallbackFontSize
  val fontSizeCssPx = with(density) { fontSize.toPx() } / density.density
  val theme = SnapshotTheme(
    dark = dark,
    linkColorArgb = colors.accentText.toArgb(),
  )
  val textColorArgb = color.toArgb()
  val hasScript = remember(rendered.htmlHash) { SnapshotScriptDetector.containsScript(rendered.tree) }

  BoxWithConstraints(modifier.fillMaxWidth()) {
    val widthPx = constraints.maxWidth
    if (!constraints.hasBoundedWidth || widthPx <= 0) {
      SnapshotPlaceholder(heightPx = null)
      return@BoxWithConstraints
    }
    val environment = SnapshotEnvironment(
      theme = theme,
      fontSizeCssPx = fontSizeCssPx,
      density = density.density,
      widthPx = widthPx,
      loadImages = loadImages,
    )
    SnapshotContent(
      rendered = rendered,
      environment = environment,
      textColorArgb = textColorArgb,
      hasScript = hasScript,
      display = display,
      style = style,
      color = color,
      renderer = renderer,
      cache = cache,
      liveCoordinator = liveCoordinator,
      liveHost = liveHost,
      liveOwnerKey = liveOwnerKey,
      contentModifier = contentModifier,
    )
  }
}

@Composable
private fun rememberSnapshotUiState(
  key: SnapshotKey,
  environment: SnapshotEnvironment,
  buildPage: suspend () -> WebPage,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
): SnapshotUiState {
  val latestBuildPage by rememberUpdatedState(buildPage)
  val state by produceState<SnapshotUiState>(
    SnapshotUiState.Loading(null),
    key,
    environment,
    renderer,
    cache,
  ) {
    val cached = cache.get(key, environment)
    if (cached != null) {
      value = SnapshotUiState.Ready(cached)
      return@produceState
    }
    value = SnapshotUiState.Loading(cache.lastKnownHeightPx(key.htmlHash, environment))
    val page = latestBuildPage()
    val request = SnapshotRequest(
      page = page,
      environment = environment,
      javaScriptRequested = key.javaScriptRequested,
    )
    value = when (val result = renderer.render(request)) {
      is SnapshotResult.Ready -> {
        cache.put(key, environment, result.bitmap)
        SnapshotUiState.Ready(result.bitmap)
      }
      SnapshotResult.Failed -> SnapshotUiState.Failed
      SnapshotResult.Unavailable -> SnapshotUiState.Unavailable
    }
  }
  return state
}

private fun SnapshotUiState.activationStage(requested: Boolean, status: WebScriptStatus) = when {
  this is SnapshotUiState.Loading -> LiveActivationStage.Loading
  this is SnapshotUiState.Ready && requested -> LiveActivationStage.ReadyWithScripts
  this is SnapshotUiState.Ready && status == WebScriptStatus.AskToRun -> LiveActivationStage.WaitingForAllowance
  else -> LiveActivationStage.BlockedOrFailed
}

@Composable
private fun SnapshotContent(
  rendered: RenderedMessage.Rendered,
  environment: SnapshotEnvironment,
  textColorArgb: Int,
  hasScript: Boolean,
  display: WebTierDisplay,
  style: TextStyle,
  color: Color,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
  liveCoordinator: LiveWebCoordinator,
  liveHost: LiveWebViewHost,
  liveOwnerKey: LiveOwnerKey,
  modifier: Modifier = Modifier,
  contentModifier: Modifier = Modifier,
) {
  val token = remember(liveOwnerKey) { LiveWebToken(liveOwnerKey) }
  val scriptStatus = display.javaScript.scriptStatus(hasScript)
  val activeToken by liveCoordinator.activeToken.collectAsState()
  val isLive = activeToken === token && liveHost.isSupported
  val fallback = stringResource(Res.string.details_summary)
  val details = remember(rendered.tree, fallback) { indexWebDetails(rendered.tree, fallback) }
  val sections = remember(details, display.blockStates) { LiveSections(details, display.blockStates) }
  val snapshotChoices = if (isLive) null else sections.choices
  val effectiveTree = remember(details, snapshotChoices, environment) { sections.tree }
  val effectiveHtmlHash = remember(rendered.htmlHash, effectiveTree) {
    if (effectiveTree === rendered.tree) rendered.htmlHash else sha256Hex(effectiveTree.html)
  }
  val jsRequested = display.javaScript.requestsJavaScript(hasScript)
  val key = SnapshotKey(effectiveHtmlHash, textColorArgb, javaScriptRequested = jsRequested)
  val memoizedPage = remember(effectiveHtmlHash, environment, textColorArgb) {
    AsyncLazy {
      withContext(Dispatchers.Default) {
        WebDocument.build(effectiveTree, SnapshotDocument.baseStylesheet(environment, textColorArgb))
      }
    }
  }
  val state = rememberSnapshotUiState(key, environment, memoizedPage::get, renderer, cache)
  val onRunScripts = rememberRunScriptsAndGoLive(
    token, state.activationStage(jsRequested, scriptStatus), liveCoordinator, liveHost, display.onRunScripts,
  )
  val liveWiring = LiveWebSessionWiring(token, liveCoordinator, liveHost, onRunScripts)
  when (state) {
    is SnapshotUiState.Loading -> Column(
      modifier = modifier,
      verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      SnapshotPlaceholder(heightPx = state.lastKnownHeightPx, modifier = contentModifier)
      WebViewFooter(scriptStatus, display.overrideSource, onRunScripts)
    }
    is SnapshotUiState.Ready -> ReadyWebMessage(
      key = key,
      bitmap = state.bitmap,
      environment = environment,
      scriptStatus = scriptStatus,
      display = display,
      buildPage = memoizedPage::get,
      renderer = renderer,
      cache = cache,
      live = liveWiring,
      isLive = isLive,
      sections = sections,
      modifier = modifier,
      contentModifier = contentModifier,
    )
    SnapshotUiState.Failed -> SnapshotFallback(rendered.rawText, style, color, modifier.then(contentModifier))
    SnapshotUiState.Unavailable ->
      Text(text = rendered.rawText, style = style, color = color, modifier = modifier.then(contentModifier))
  }
}

@Composable
private fun ReadyWebMessage(
  key: SnapshotKey,
  bitmap: SnapshotBitmap,
  environment: SnapshotEnvironment,
  scriptStatus: WebScriptStatus,
  display: WebTierDisplay,
  buildPage: suspend () -> WebPage,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
  live: LiveWebSessionWiring,
  isLive: Boolean,
  sections: LiveSections,
  modifier: Modifier = Modifier,
  contentModifier: Modifier = Modifier,
) {
  val onLinkTap = LocalMessageLinkTap.current
  var liveState by remember(key, environment, isLive) { mutableStateOf<LiveWebState>(LiveWebState.Loading) }
  LaunchedEffect(isLive, key.javaScriptRequested, liveState) {
    if (isLive && !key.javaScriptRequested && (liveState as? LiveWebState.Active)?.javaScriptRunning == true) {
      live.coordinator.deactivate(live.token)
    }
  }
  val liveRequest = rememberLiveWebRequest(isLive, key, environment, buildPage, sections)
  val reduced = GlorianaTheme.reducedMotion
  val livePageShown = isLive && liveState is LiveWebState.Active
  val javaScriptRunning = (liveState as? LiveWebState.Active)?.javaScriptRunning == true
  val actions = if (isLive) null else SnapshotActions(
    sections, onLinkTap,
    goLive = if (live.host.isSupported) ({ live.coordinator.activate(live.token) }) else null,
  )

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    Box(Modifier.fillMaxWidth().then(contentModifier).snapshotActivation(actions)) {
      if (!livePageShown) {
        SnapshotPicture(key, bitmap, environment, buildPage, renderer, cache, actions)
      }
      LiveOverlaySlot(
        visible = isLive && liveRequest != null,
        reducedMotion = reduced,
        token = live.token,
        isActive = isLive,
        coordinator = live.coordinator,
        host = live.host,
        request = liveRequest,
        initialHeightPx = bitmap.contentHeightPx,
        onStateChange = { liveState = it },
        onLinkTap = onLinkTap,
        liveState = liveState,
      )
    }
    ReadyWebFooter(
      isLive = isLive,
      reduced = reduced,
      javaScriptRunning = javaScriptRunning,
      scriptStatus = scriptStatus,
      overrideSource = display.overrideSource,
      onRunScripts = live.onRunScripts,
    )
  }
}

@Composable
private fun ReadyWebFooter(
  isLive: Boolean,
  reduced: Boolean,
  javaScriptRunning: Boolean,
  scriptStatus: WebScriptStatus,
  overrideSource: TierOverrideSource,
  onRunScripts: () -> Unit,
) {
  val standard = GlorianaTheme.motion.standard
  Crossfade(
    targetState = isLive,
    animationSpec = if (reduced) snap() else standard.tween(),
  ) { live ->
    if (live) {
      LiveWebFooter(javaScriptRunning = javaScriptRunning, overrideSource = overrideSource)
    } else {
      WebViewFooter(scriptStatus = scriptStatus, overrideSource = overrideSource, onRunScripts = onRunScripts)
    }
  }
}

@Composable
private fun SnapshotPicture(
  key: SnapshotKey,
  bitmap: SnapshotBitmap,
  environment: SnapshotEnvironment,
  buildPage: suspend () -> WebPage,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
  actions: SnapshotActions?,
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
  if (TileLayout.isTiled(bitmap.contentHeightPx)) {
    TiledSnapshotColumn(
      htmlHash = key.htmlHash,
      textColorArgb = key.textColorArgb,
      javaScriptRequested = key.javaScriptRequested,
      environment = environment,
      contentHeightPx = bitmap.contentHeightPx,
      initialTile0 = bitmap,
      actions = actions,
      buildPage = buildPage,
      renderer = renderer,
      cache = cache,
      modifier = modifier,
    )
  } else {
    val heightDp = with(density) { bitmap.heightPx.toDp() }
    SnapshotTile(
      bitmap, actions,
      modifier = modifier
        .fillMaxWidth()
        .height(heightDp)
        .clip(GlorianaTheme.shapes.control),
    )
  }
}

@Composable
internal fun SnapshotPlaceholder(heightPx: Int?, modifier: Modifier = Modifier) {
  val density = LocalDensity.current
  val heightDp = if (heightPx != null && heightPx > 0) with(density) { heightPx.toDp() } else DefaultPlaceholderHeight
  Box(
    modifier
      .fillMaxWidth()
      .height(heightDp)
      .clip(GlorianaTheme.shapes.control)
      .background(GlorianaTheme.colors.surface2),
  )
}

@Composable
private fun WebViewFooter(
  scriptStatus: WebScriptStatus,
  overrideSource: TierOverrideSource,
  onRunScripts: () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val icon = if (overrideSource == TierOverrideSource.None) Res.drawable.ic_language else Res.drawable.ic_wysiwyg_20
  val label = stringResource(webViewFooterLabel(overrideSource, scriptStatus))
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
    Row(
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        painter = painterResource(icon),
        contentDescription = null,
        modifier = Modifier.size(FooterIconSize),
        tint = colors.textSubtle,
      )
      Text(
        text = label,
        style = GlorianaTheme.type.material.labelSmall,
        color = colors.textSubtle,
      )
    }
    if (scriptStatus == WebScriptStatus.AskToRun) {
      GlorianaButton(
        label = stringResource(Res.string.run_scripts_in_chat),
        onClick = onRunScripts,
        kind = ButtonKind.Secondary,
        icon = Res.drawable.ic_play_arrow_20,
        size = ButtonSize.Small,
      )
    }
  }
}

private val WebViewFooterLabels: Map<Pair<TierOverrideSource, WebScriptStatus>, StringResource> = mapOf(
  (TierOverrideSource.None to WebScriptStatus.AllowedOrNone) to Res.string.web_view_footer,
  (TierOverrideSource.None to WebScriptStatus.ScriptsOff) to Res.string.web_view_footer_scripts_off,
  (TierOverrideSource.None to WebScriptStatus.GateBlocked) to Res.string.web_view_footer_gate_blocked,
  (TierOverrideSource.None to WebScriptStatus.AskToRun) to Res.string.web_view_footer_script_waiting,
  (TierOverrideSource.Message to WebScriptStatus.AllowedOrNone) to Res.string.web_view_footer_message_override,
  (TierOverrideSource.Message to WebScriptStatus.ScriptsOff) to Res.string.web_view_footer_message_override_scripts_off,
  (TierOverrideSource.Message to WebScriptStatus.GateBlocked) to
    Res.string.web_view_footer_message_override_gate_blocked,
  (TierOverrideSource.Message to WebScriptStatus.AskToRun) to
    Res.string.web_view_footer_message_override_script_waiting,
  (TierOverrideSource.Chat to WebScriptStatus.AllowedOrNone) to Res.string.web_view_footer_chat_override,
  (TierOverrideSource.Chat to WebScriptStatus.ScriptsOff) to Res.string.web_view_footer_chat_override_scripts_off,
  (TierOverrideSource.Chat to WebScriptStatus.GateBlocked) to Res.string.web_view_footer_chat_override_gate_blocked,
  (TierOverrideSource.Chat to WebScriptStatus.AskToRun) to Res.string.web_view_footer_chat_override_script_waiting,
)

private fun webViewFooterLabel(overrideSource: TierOverrideSource, status: WebScriptStatus): StringResource =
  WebViewFooterLabels.getValue(overrideSource to status)

@Composable
private fun SnapshotFallback(
  rawText: String,
  style: TextStyle,
  color: Color,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    Text(text = rawText, style = style, color = color)
    HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
    Row(
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        painter = painterResource(Res.drawable.ic_error),
        contentDescription = null,
        modifier = Modifier.size(ErrorIconSize),
        tint = colors.dangerText,
      )
      Text(
        text = stringResource(Res.string.render_error_web_view),
        style = GlorianaTheme.type.material.bodySmall,
        color = colors.dangerText,
      )
    }
  }
}
