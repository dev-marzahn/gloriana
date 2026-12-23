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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import dev.marzahn.gloriana.ui.rendering.TellOnceLaidOut
import dev.marzahn.gloriana.ui.rendering.blocks.indexWebDetails
import dev.marzahn.gloriana.ui.rendering.web.live.LiveSections
import dev.marzahn.gloriana.ui.resources.details_summary
import dev.marzahn.gloriana.ui.rendering.blocks.rememberLocalBlockStates
import dev.marzahn.gloriana.ui.rendering.links.LocalMessageLinkTap
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.LiveReveal
import dev.marzahn.gloriana.ui.rendering.web.LocalSectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.RevealOutcome
import dev.marzahn.gloriana.ui.rendering.web.RevealTicket
import dev.marzahn.gloriana.ui.rendering.web.SectionReveal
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
import dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles.VisibleBand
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
      visibleBand: VisibleBand?,
      environment: SnapshotEnvironment,
      renderer: SnapshotRenderer,
      cache: SnapshotCache,
    ): Boolean {
      if (tiles == null || previous == null || previous.variant.key == variant.key) return true
      return tiles.prepare(previous.bitmap.contentHeightPx, visibleBand, variant, environment, renderer, cache)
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
  onLaidOut: () -> Unit = {},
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
      onLaidOut = onLaidOut,
      contentModifier = contentModifier,
    )
  }
}

private class VisibleBandHolder {
  var current: VisibleBand? = null
}

private class SnapshotPublication(initial: SnapshotUiState) {
  var published by mutableStateOf(initial)
    private set
  private var lastShown: SnapshotUiState.Ready? = null

  fun joinReveal(variant: SnapshotVariant, generation: SectionReveal.Generation?): RevealTicket? {
    val previous = lastShown
    val changed = previous != null && previous.variant.key != variant.key
    return if (changed) generation?.joinSnapshot() else null
  }

  suspend fun load(
    cached: SnapshotUiState.Ready?,
    variant: SnapshotVariant,
    visibleBand: VisibleBand?,
    variants: SnapshotVariants,
    environment: SnapshotEnvironment,
    renderer: SnapshotRenderer,
    cache: SnapshotCache,
  ): SnapshotUiState {
    val current = published
    if (current is SnapshotUiState.Loading && current.lastKnownHeightPx == null) {
      published = SnapshotUiState.Loading(cache.lastKnownHeightPx(variant.key.htmlHash, environment))
    }
    return loadSnapshotState(
      cached, variant, published as? SnapshotUiState.Ready, visibleBand, variants, environment, renderer, cache,
    )
  }

  suspend fun publish(ready: SnapshotUiState, ticket: RevealTicket?) {
    if (published == ready) {
      ticket?.cancel()
      return
    }
    try {
      if (ticket == null) {
        published = ready
      } else {
        ticket.awaitOrCancel(ready is SnapshotUiState.Ready) { outcome ->
          if (outcome != RevealOutcome.Superseded) published = ready
        }
      }
    } finally {
      ticket?.cancel()
    }
  }

  fun shown(cached: SnapshotUiState.Ready?, ticket: RevealTicket?, variants: SnapshotVariants): SnapshotUiState {
    val immediate = ticket == null && cached?.canShowImmediately(published, variants) == true
    val current = if (immediate) cached else published
    (current as? SnapshotUiState.Ready)?.let { lastShown = it }
    return current
  }
}

@Composable
private fun rememberSnapshotUiState(
  variant: SnapshotVariant,
  environment: SnapshotEnvironment,
  variants: SnapshotVariants,
  cache: SnapshotCache,
  renderer: SnapshotRenderer,
  generation: SectionReveal.Generation?,
  visibleBand: VisibleBandHolder,
): SnapshotUiState {
  val seen = remember(variant.key, variants) { cache.seenBeforeNow(variant.key, environment) }
  val cached = remember(variant, seen) { seen?.bitmap?.let { SnapshotUiState.Ready(variant, it) } }
  val pipeline = remember { SnapshotPublication(cached ?: SnapshotUiState.Loading(seen?.lastKnownHeightPx)) }
  val openGeneration = generation?.takeUnless { it.isCompleted }
  val ticket = remember(variant.key, variants, openGeneration) { pipeline.joinReveal(variant, openGeneration) }
  DisposableEffect(ticket) { onDispose { ticket?.cancel() } }
  var resolved by remember(variant.key, variants) { mutableStateOf<SnapshotUiState?>(null) }
  LaunchedEffect(variant.key, variants) {
    resolved = pipeline.load(cached, variant, visibleBand.current, variants, environment, renderer, cache)
  }
  LaunchedEffect(variant.key, variants, ticket, resolved) {
    resolved?.let { pipeline.publish(it, ticket) }
  }
  return pipeline.shown(cached, ticket, variants)
}

private suspend fun loadSnapshotState(
  cached: SnapshotUiState.Ready?,
  variant: SnapshotVariant,
  previous: SnapshotUiState.Ready?,
  visibleBand: VisibleBand?,
  variants: SnapshotVariants,
  environment: SnapshotEnvironment,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
): SnapshotUiState {
  val tapped = variants.takeTapped(variant)
  val result = cached?.let { SnapshotResult.Ready(it.bitmap) } ?: variants.render(variant)
  return when (result) {
    is SnapshotResult.Ready -> {
      val height = if (tapped && previous != null) HeightChange.FollowsTap else HeightChange.Snaps
      val next = SnapshotUiState.Ready(variant, result.bitmap, height)
      if (next.readyToReplace(previous, visibleBand, environment, renderer, cache)) next else SnapshotUiState.Failed
    }
    is SnapshotResult.Failed -> SnapshotUiState.Failed
    SnapshotResult.Unavailable -> SnapshotUiState.Unavailable
  }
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
  onLaidOut: () -> Unit,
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
  val generation = rowAnchor.reveal.current
  val sections = remember(details, display.blockStates) { LiveSections(details, display.blockStates) }
  val liveChoicesRef = remember(isLive) { arrayOfNulls<Map<String, Boolean>>(1) }
  val openGeneration = generation?.takeUnless { it.isCompleted }
  val liveReveal = remember(isLive, openGeneration, sections.choices) {
    val previousChoices = liveChoicesRef[0]
    liveChoicesRef[0] = sections.choices
    val changed = previousChoices != null && previousChoices != sections.choices
    if (isLive && changed) openGeneration?.claimLive() else null
  }
  DisposableEffect(liveReveal) { onDispose { liveReveal?.cancel() } }
  val snapshotChoices = if (isLive) null else sections.choices
  val jsRequested = display.javaScript.requestsJavaScript(hasScript)
  val messageKey = SnapshotKey(rendered.htmlHash, textColorArgb, javaScriptRequested = jsRequested)
  val scope = rememberCoroutineScope()
  val variants = remember(rendered, details, messageKey, environment, renderer, cache) {
    SnapshotVariants(rendered, details, messageKey, environment, renderer, cache, scope)
  }
  val variant = remember(variants, snapshotChoices) { variants.variant(sections.choices) }
  val visibleBand = remember(messageKey, environment) { VisibleBandHolder() }
  val state = key(messageKey, environment) {
    rememberSnapshotUiState(variant, environment, variants, cache, renderer, generation, visibleBand)
  }
  val liveWiring = LiveWebSessionWiring(token, liveCoordinator, liveHost)
  GoLiveOnceScriptsRun(liveWiring, state.activationStage(jsRequested, scriptStatus))
  val followsTap = (state as? SnapshotUiState.Ready)?.height == HeightChange.FollowsTap
  val spec = GlorianaTheme.motion.spatial.default.spec<Int>().takeIf { followsTap && !GlorianaTheme.reducedMotion }
  val baseFrame = if (isLive) modifier else modifier.followHeight(spec, rowAnchor.takeIf { followsTap })
  val frame = baseFrame.onGloballyPositioned { coords ->
    val visible = coords.boundsInWindow(clipBounds = true)
    val top = coords.positionInWindow().y
    val viewport = coords.findRootCoordinates().size.height.toFloat()
    visibleBand.current = VisibleBand(visible.top - top, visible.bottom - top, viewport)
  }
  Box(frame) {
    when (state) {
      is SnapshotUiState.Loading -> SnapshotPlaceholder(state.lastKnownHeightPx, contentModifier)
      is SnapshotUiState.Ready -> ReadyWebMessage(
        variant, state, spec, environment, renderer, cache, liveWiring, isLive, sections, liveReveal, variants,
        contentModifier = contentModifier,
      )
      SnapshotUiState.Failed -> SnapshotFallback(rendered.rawText, style, color, contentModifier)
      SnapshotUiState.Unavailable ->
        Text(text = rendered.rawText, style = style, color = color, modifier = contentModifier)
    }
    if (state !is SnapshotUiState.Loading) TellOnceLaidOut(onLaidOut)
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
  liveReveal: LiveReveal?,
  variants: SnapshotVariants,
  modifier: Modifier = Modifier,
  contentModifier: Modifier = Modifier,
) {
  val key = variant.key
  val onLinkTap = LocalMessageLinkTap.current
  var liveState by remember(key, environment, isLive) { mutableStateOf<LiveWebState>(LiveWebState.Loading) }
  SideEffect(isLive, key.javaScriptRequested, liveState) {
    if (isLive && !key.javaScriptRequested && (liveState as? LiveWebState.Active)?.javaScriptRunning == true) {
      live.coordinator.deactivate(live.token)
    }
  }
  val reduced = GlorianaTheme.reducedMotion
  val motion = GlorianaTheme.motion
  val sectionMotion = remember(motion, reduced) { if (reduced) null else SectionMotion.of(motion) }
  val liveRequest = rememberLiveWebRequest(
    isLive, key, environment, { variant.livePage(sectionMotion) }, sections, sectionMotion, liveReveal,
  )
  val livePageShown = isLive && liveState is LiveWebState.Active
  val actions = if (isLive) null else SnapshotActions(
    sections, onLinkTap,
    goLive = if (live.host.isSupported) ({ live.coordinator.activate(live.token) }) else null,
    variants = variants,
  )

  Box(modifier.fillMaxWidth().then(contentModifier).snapshotActivation(actions)) {
    if (!livePageShown) {
      if (reduced) {
        SnapshotPicture(shown, environment, renderer, cache, actions)
      } else {
        SnapshotCrossFade(shown, heightSpec) { picture, outgoing ->
          val pictureActions = actions.takeUnless { outgoing }
          val placement = if (outgoing) Modifier.clearAndSetSemantics {} else Modifier
          SnapshotPicture(picture, environment, renderer, cache, pictureActions, placement)
        }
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
      val snapSwap = heightSpec == null && to > from
      val enter = if (snapSwap) EnterTransition.None else motion.fadeInLayout()
      val exit = when {
        snapSwap -> ExitTransition.None
        to < from && heightSpec != null ->
          fadeOut(holdWhileHeightFollows(heightSpec, from, to)) + ExitTransition.KeepUntilTransitionsFinished
        else -> ExitTransition.KeepUntilTransitionsFinished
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
