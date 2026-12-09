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
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.ic_language
import dev.marzahn.gloriana.ui.resources.render_error_web_view
import dev.marzahn.gloriana.ui.resources.web_view_footer
import dev.marzahn.gloriana.ui.resources.web_view_footer_scripts_off
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
      style = style,
      color = color,
      renderer = renderer,
      cache = cache,
    )
  }
}

@Composable
private fun SnapshotContent(
  rendered: RenderedMessage.Rendered,
  environment: SnapshotEnvironment,
  textColorArgb: Int,
  hasScript: Boolean,
  style: TextStyle,
  color: Color,
  renderer: SnapshotRenderer,
  cache: SnapshotCache,
) {
  val density = LocalDensity.current
  val key = SnapshotKey(htmlHash = rendered.htmlHash, textColorArgb = textColorArgb)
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
    when (val result = renderer.render(SnapshotRequest(page = page, environment = environment))) {
      is SnapshotResult.Ready -> {
        cache.put(key, environment, result.bitmap)
        value = SnapshotUiState.Ready(result.bitmap)
      }
      SnapshotResult.Failed -> {
        value = SnapshotUiState.Failed
      }
      SnapshotResult.Unavailable -> {
        value = SnapshotUiState.Unavailable
      }
    }
  }

  when (val current = state) {
    is SnapshotUiState.Loading -> Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
      SnapshotPlaceholder(heightPx = current.lastKnownHeightPx)
      WebViewFooter(hasScript = hasScript)
    }
    is SnapshotUiState.Ready -> Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
      val heightDp = with(density) { current.bitmap.heightPx.toDp() }
      Image(
        bitmap = current.bitmap.image,
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        modifier = Modifier
          .fillMaxWidth()
          .height(heightDp)
          .clip(GlorianaTheme.shapes.control),
      )
      WebViewFooter(hasScript = hasScript)
    }
    SnapshotUiState.Failed -> SnapshotFallback(rendered.rawText, style, color)
    SnapshotUiState.Unavailable -> Text(text = rendered.rawText, style = style, color = color)
  }
}

@Composable
private fun SnapshotPlaceholder(heightPx: Int?) {
  val density = LocalDensity.current
  val heightDp = if (heightPx != null && heightPx > 0) with(density) { heightPx.toDp() } else DefaultPlaceholderHeight
  Box(
    Modifier
      .fillMaxWidth()
      .height(heightDp)
      .clip(GlorianaTheme.shapes.control)
      .background(GlorianaTheme.colors.surface2),
  )
}

@Composable
private fun WebViewFooter(hasScript: Boolean) {
  val colors = GlorianaTheme.colors
  val label = if (hasScript) {
    stringResource(Res.string.web_view_footer_scripts_off)
  } else {
    stringResource(Res.string.web_view_footer)
  }
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
    Row(
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        painter = painterResource(Res.drawable.ic_language),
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
  }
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
