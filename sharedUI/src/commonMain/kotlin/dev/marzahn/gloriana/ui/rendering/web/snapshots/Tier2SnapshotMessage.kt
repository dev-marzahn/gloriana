package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import dev.marzahn.gloriana.ui.rendering.blocks.indexWebDetails
import dev.marzahn.gloriana.ui.rendering.web.live.LiveSections
import dev.marzahn.gloriana.ui.resources.details_summary
import dev.marzahn.gloriana.ui.rendering.blocks.rememberLocalBlockStates
import dev.marzahn.gloriana.ui.rendering.links.LocalMessageLinkTap
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.document.HighlightLook
import dev.marzahn.gloriana.ui.rendering.web.document.SectionLook
import dev.marzahn.gloriana.ui.rendering.web.document.SectionMotion
import dev.marzahn.gloriana.ui.rendering.web.live.GoLiveOnceScriptsRun
import dev.marzahn.gloriana.ui.rendering.web.live.LiveActivationStage
import dev.marzahn.gloriana.ui.rendering.web.live.LiveOverlaySlot
import dev.marzahn.gloriana.ui.rendering.web.live.LiveOwnerKey
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebSessionWiring
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebState
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebToken
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.live.rememberLiveWebRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.SnapshotTiles
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.TileLayout
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.TiledSnapshotColumn
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.render_error_web_view
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.fadeInLayout
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private val DefaultPlaceholderHeight = 120.dp
private val ErrorIconSize = 16.dp
private const val NANOS_PER_MILLI = 1_000_000L

private sealed interface SnapshotUiState {
  data class Loading(val lastKnownHeightPx: Int?) : SnapshotUiState

  data class Ready(
    val variant: SnapshotVariant,
    val bitmap: SnapshotBitmap,
    val height: HeightChange = HeightChange.Snaps,
  ) : SnapshotUiState {
    val tiles = if (TileLayout.isTiled(bitmap.contentHeightPx)) SnapshotTiles(bitmap) else null

    fun canShowImmediately(state: SnapshotUiState, variants: SnapshotVariants): Boolean {
      val current = state as? Ready
      return tiles == null && current?.variant?.key != variant.key && !variants.tappedTowards(variant)
    }

    suspend fun readyToReplace(
      previous: Ready?,
      environment: SnapshotEnvironment,
      renderer: SnapshotRenderer,
      cache: SnapshotCache,
    ): Boolean {
      val oldTiles = previous?.tiles ?: return true
      return tiles == null || previous.variant.key == variant.key ||
        tiles.prepare(oldTiles, variant, environment, renderer, cache)
    }
  }

  data object Failed : SnapshotUiState

  data object Unavailable : SnapshotUiState
}

private enum class HeightChange { Snaps, FollowsTap }

@Composable
fun Tier2SnapshotMessage(
  rendered: RenderedMessage.Rendered,
  style: TextStyle,
  color: Color,
  loadImages: Boolean,
  modifier: Modifier = Modifier,
  contentModifier: Modifier = Modifier,
  display: WebTierDisplay = WebTierDisplay(blockStates = rememberLocalBlockStates()),
  renderer: SnapshotRenderer = koinInject(),
  cache: SnapshotCache = koinInject(),
  liveCoordinator: LiveWebCoordinator = koinInject(),
  liveHost: LiveWebViewHost = koinInject(),
  liveOwnerKey: LiveOwnerKey = LiveOwnerKey.Standalone,
) {
  val density = LocalDensity.current
  val colors = GlorianaTheme.colors
  val dark = GlorianaTheme.dark
  val fontSize = style.fontSize.takeOrElse { GlorianaTheme.type.message.fontSize }
  val fontSizeCssPx = with(density) { fontSize.toPx() } / density.density
  val theme = SnapshotTheme(
    dark = dark,
    linkColorArgb = colors.accentText.toArgb(),
    sections = SectionLook.of(colors, GlorianaTheme.type, density),
    highlights = HighlightLook.of(GlorianaTheme.chat.highlights, colors.surface2, colors.text),
  )
  val textColorArgb = color.toArgb()
  val hasScript = rendered.tree.containsScript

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
  variant: SnapshotVariant,
  environment: SnapshotEnvironment,
  variants: SnapshotVariants,
  cache: SnapshotCache,
  renderer: SnapshotRenderer,
): SnapshotUiState {
  val seen = remember(variant.key, variants) { cache.seenBeforeNow(variant.key, environment) }
  val cached = remember(variant, seen) { seen?.bitmap?.let { SnapshotUiState.Ready(variant, it) } }
  val initial = cached ?: SnapshotUiState.Loading(seen?.lastKnownHeightPx)
  val state by produceState<SnapshotUiState>(initial, variant.key, variants) {
    val loading = value as? SnapshotUiState.Loading
    if (loading != null && loading.lastKnownHeightPx == null) {
      value = SnapshotUiState.Loading(cache.lastKnownHeightPx(variant.key.htmlHash, environment))
    }
    val result = if (cached == null) variants.render(variant) else SnapshotResult.Ready(cached.bitmap)
    val tapped = variants.takeTapped(variant)
    value = when (result) {
      is SnapshotResult.Ready -> {
        val previous = value as? SnapshotUiState.Ready
        val height = if (tapped && previous != null) HeightChange.FollowsTap else HeightChange.Snaps
        val next = SnapshotUiState.Ready(variant, result.bitmap, height)
        if (next.readyToReplace(previous, environment, renderer, cache)) next else SnapshotUiState.Failed
      }
      SnapshotResult.Failed -> SnapshotUiState.Failed
      SnapshotResult.Unavailable -> SnapshotUiState.Unavailable
    }
  }
  return if (cached != null && cached.canShowImmediately(state, variants)) cached else state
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
  val rowAnchor = LocalSectionMoveAnchor.current
  val sections = remember(details, display.blockStates) { LiveSections(details, display.blockStates) }
  val snapshotChoices = if (isLive) null else sections.choices
  val jsRequested = display.javaScript.requestsJavaScript(hasScript)
  val messageKey = SnapshotKey(rendered.htmlHash, textColorArgb, javaScriptRequested = jsRequested)
  val scope = rememberCoroutineScope()
  val variants = remember(rendered, details, messageKey, environment, renderer, cache) {
    SnapshotVariants(rendered, details, messageKey, environment, renderer, cache, scope)
  }
  val variant = remember(variants, snapshotChoices) { variants.variant(sections.choices) }
  val state = key(messageKey, environment) {
    rememberSnapshotUiState(variant, environment, variants, cache, renderer)
  }
  val liveWiring = LiveWebSessionWiring(token, liveCoordinator, liveHost)
  GoLiveOnceScriptsRun(liveWiring, state.activationStage(jsRequested, scriptStatus))
  val followsTap = (state as? SnapshotUiState.Ready)?.height == HeightChange.FollowsTap
  val spec = GlorianaTheme.motion.spatial.default.spec<Int>().takeIf { followsTap && !GlorianaTheme.reducedMotion }
  val anchor = rowAnchor.takeIf { followsTap }
  val frame = if (isLive) modifier else modifier.followHeight(spec, anchor)
  Box(frame) {
    when (state) {
      is SnapshotUiState.Loading -> SnapshotPlaceholder(state.lastKnownHeightPx, contentModifier)
      is SnapshotUiState.Ready -> ReadyWebMessage(
        variant = variant,
        shown = state,
        heightSpec = spec,
        environment = environment,
        renderer = renderer,
        cache = cache,
        live = liveWiring,
        isLive = isLive,
        sections = sections,
        variants = variants,
        contentModifier = contentModifier,
      )
      SnapshotUiState.Failed -> SnapshotFallback(rendered.rawText, style, color, contentModifier)
      SnapshotUiState.Unavailable ->
        Text(text = rendered.rawText, style = style, color = color, modifier = contentModifier)
    }
  }
}

@Composable
private fun ReadyWebMessage(
  variant: SnapshotVariant,
  shown: SnapshotUiState.Ready,
  heightSpec: FiniteAnimationSpec<Int>?,
  environment: SnapshotEnvironment,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
  live: LiveWebSessionWiring,
  isLive: Boolean,
  sections: LiveSections,
  variants: SnapshotVariants,
  modifier: Modifier = Modifier,
  contentModifier: Modifier = Modifier,
) {
  val key = variant.key
  val onLinkTap = LocalMessageLinkTap.current
  var liveState by remember(key, environment, isLive) { mutableStateOf<LiveWebState>(LiveWebState.Loading) }
  LaunchedEffect(isLive, key.javaScriptRequested, liveState) {
    if (isLive && !key.javaScriptRequested && (liveState as? LiveWebState.Active)?.javaScriptRunning == true) {
      live.coordinator.deactivate(live.token)
    }
  }
  val reduced = GlorianaTheme.reducedMotion
  val motion = GlorianaTheme.motion
  val sectionMotion = remember(motion, reduced) { if (reduced) null else SectionMotion.of(motion) }
  val liveRequest =
    rememberLiveWebRequest(isLive, key, environment, { variant.livePage(sectionMotion) }, sections, sectionMotion)
  val livePageShown = isLive && liveState is LiveWebState.Active
  val actions = if (isLive) null else SnapshotActions(
    sections, onLinkTap,
    goLive = if (live.host.isSupported) ({ live.coordinator.activate(live.token) }) else null,
    variants = variants,
  )

  Box(modifier.fillMaxWidth().then(contentModifier).snapshotActivation(actions)) {
    if (!livePageShown) {
      SnapshotCrossFade(shown, reduced, heightSpec) { picture, outgoing ->
        val pictureActions = actions.takeUnless { outgoing }
        val placement = if (outgoing) Modifier.clearAndSetSemantics {} else Modifier
        SnapshotPicture(picture, environment, renderer, cache, pictureActions, placement)
      }
    }
    LiveOverlaySlot(
      visible = isLive && liveRequest != null,
      reducedMotion = reduced,
      token = live.token,
      isActive = isLive,
      coordinator = live.coordinator,
      host = live.host,
      request = liveRequest,
      initialHeightPx = shown.bitmap.contentHeightPx,
      onStateChange = { liveState = it },
      onLinkTap = onLinkTap,
      liveState = liveState,
    )
  }
}

@Composable
private fun SnapshotCrossFade(
  shown: SnapshotUiState.Ready,
  reducedMotion: Boolean,
  heightSpec: FiniteAnimationSpec<Int>?,
  content: @Composable (picture: SnapshotUiState.Ready, outgoing: Boolean) -> Unit,
) {
  val motion = GlorianaTheme.motion
  AnimatedContent(
    targetState = shown,
    contentKey = { it.variant.key },
    contentAlignment = Alignment.TopStart,
    transitionSpec = {
      val from = initialState.bitmap.contentHeightPx
      val to = targetState.bitmap.contentHeightPx
      val enter = if (reducedMotion) EnterTransition.None else motion.fadeInLayout()
      val exit = if (to < from && heightSpec != null) {
        fadeOut(holdWhileHeightFollows(heightSpec, from, to)) + ExitTransition.KeepUntilTransitionsFinished
      } else {
        ExitTransition.KeepUntilTransitionsFinished
      }
      (enter togetherWith exit) using SizeTransform(clip = false) { _, _ -> snap() }
    },
  ) { picture -> content(picture, transition.targetState == EnterExitState.PostExit) }
}

@Suppress("RawAnimationDuration")
private fun holdWhileHeightFollows(spec: FiniteAnimationSpec<Int>?, from: Int, to: Int): FiniteAnimationSpec<Float> {
  val follow = spec ?: return snap()
  val followMillis = TargetBasedAnimation(follow, Int.VectorConverter, from, to).durationNanos / NANOS_PER_MILLI
  return snap(delayMillis = followMillis.toInt())
}

@Composable
private fun SnapshotPicture(
  picture: SnapshotUiState.Ready,
  environment: SnapshotEnvironment,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
  actions: SnapshotActions?,
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
  val (variant, bitmap) = picture
  val key = variant.key
  if (picture.tiles != null) {
    TiledSnapshotColumn(
      htmlHash = key.htmlHash,
      textColorArgb = key.textColorArgb,
      javaScriptRequested = key.javaScriptRequested,
      environment = environment,
      tiles = picture.tiles,
      actions = actions,
      buildPage = variant::page,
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
