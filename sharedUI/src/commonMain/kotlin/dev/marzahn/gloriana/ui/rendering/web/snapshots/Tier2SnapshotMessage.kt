package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.foundation.Image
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.pipeline.TierOverrideSource
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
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
  modifier: Modifier = Modifier,
  contentModifier: Modifier = Modifier,
  display: WebTierDisplay = WebTierDisplay(onRunScripts = {}),
  renderer: SnapshotRenderer = koinInject(),
  cache: SnapshotCache = koinInject(),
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
      contentModifier = contentModifier,
    )
  }
}

@Composable
private fun rememberSnapshotUiState(
  rendered: RenderedMessage.Rendered,
  environment: SnapshotEnvironment,
  textColorArgb: Int,
  javaScriptRequested: Boolean,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
): SnapshotUiState {
  val key = SnapshotKey(
    htmlHash = rendered.htmlHash,
    textColorArgb = textColorArgb,
    javaScriptRequested = javaScriptRequested,
  )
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
    val headStyle = SnapshotDocument.baseStylesheet(environment, textColorArgb)
    val page = withContext(Dispatchers.Default) { WebDocument.build(rendered.tree, headStyle) }
    val request = SnapshotRequest(page = page, environment = environment, javaScriptRequested = javaScriptRequested)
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
  modifier: Modifier = Modifier,
  contentModifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
  val scriptStatus = display.javaScript.scriptStatus(hasScript)
  val state = rememberSnapshotUiState(
    rendered = rendered,
    environment = environment,
    textColorArgb = textColorArgb,
    javaScriptRequested = display.javaScript.requestsJavaScript(hasScript),
    renderer = renderer,
    cache = cache,
  )
  when (state) {
    is SnapshotUiState.Loading -> Column(
      modifier = modifier,
      verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      SnapshotPlaceholder(heightPx = state.lastKnownHeightPx, modifier = contentModifier)
      WebViewFooter(scriptStatus, display.overrideSource, display.onRunScripts)
    }
    is SnapshotUiState.Ready -> Column(
      modifier = modifier,
      verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      val heightDp = with(density) { state.bitmap.heightPx.toDp() }
      Image(
        bitmap = state.bitmap.image,
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        modifier = contentModifier
          .fillMaxWidth()
          .height(heightDp)
          .clip(GlorianaTheme.shapes.control),
      )
      WebViewFooter(scriptStatus, display.overrideSource, display.onRunScripts)
    }
    SnapshotUiState.Failed -> SnapshotFallback(rendered.rawText, style, color, modifier.then(contentModifier))
    SnapshotUiState.Unavailable ->
      Text(text = rendered.rawText, style = style, color = color, modifier = modifier.then(contentModifier))
  }
}

@Composable
private fun SnapshotPlaceholder(heightPx: Int?, modifier: Modifier = Modifier) {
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
