package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.IconButtonKind
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.rendering.links.MessageLinkHost
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.greeting_next
import dev.marzahn.gloriana.ui.resources.greeting_previous
import dev.marzahn.gloriana.ui.resources.greeting_use
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_chevron_left
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.picker_count
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private val StepButtonSize = 48.dp
private val StepButtonSizeDense = 40.dp

@Composable
fun ColumnScope.GreetingReader(
  greetings: List<String>,
  start: Int,
  onUse: (Int) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  onCopyLink: () -> Unit = {},
) {
  val spacing = GlorianaTheme.spacing
  val colors = GlorianaTheme.colors
  val pager = rememberPagerState(initialPage = start) { greetings.size }
  val scope = rememberCoroutineScope()
  val focus = remember { FocusRequester() }
  val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
  val reducedMotion = GlorianaTheme.reducedMotion
  val glide = GlorianaTheme.motion.spatial.default.specWithoutOvershoot<Float>()
  val step: (Int) -> Unit = { by ->
    val target = (pager.currentPage + by).coerceIn(0, greetings.lastIndex)
    scope.launch {
      if (reducedMotion) pager.scrollToPage(target) else pager.animateScrollToPage(target, animationSpec = glide)
    }
  }
  val position = pager.currentPage
  PickerHeader(
    greetingName(greetingAt(position)),
    PickerExit.Back,
    onBack,
    subtitle = stringResource(Res.string.picker_count, position + 1, greetings.size),
  )
  HorizontalPager(
    pager,
    modifier
      .weight(1f)
      .fillMaxWidth()
      .focusRequester(focus)
      .focusable()
      .onPreviewKeyEvent { event ->
        val forward = when (event.key) {
          Key.DirectionRight -> ltr
          Key.DirectionLeft -> !ltr
          else -> return@onPreviewKeyEvent false
        }
        if (event.type == KeyEventType.KeyDown) step(if (forward) 1 else -1)
        true
      },
    key = { it },
  ) { page ->
    val gutter = GlorianaTheme.gutter
    MessageLinkHost(onCopyLink = onCopyLink) {
      Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(gutter, spacing.s12)) {
        val rendered = remember(greetings[page]) { MessagePipeline.renderStandalone(greetings[page]) }
        MessageBody(rendered, GlorianaTheme.type.reading, colors.text)
      }
    }
  }
  ReaderFoot(position, greetings.lastIndex, step) { onUse(position) }
  LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun ReaderFoot(position: Int, last: Int, step: (Int) -> Unit, onUse: () -> Unit) {
  val spacing = GlorianaTheme.spacing
  val stepSize = if (GlorianaTheme.widthClass == WidthClass.Expanded) StepButtonSizeDense else StepButtonSize
  Row(
    Modifier.fillMaxWidth().padding(start = GlorianaTheme.gutter, end = GlorianaTheme.gutter, bottom = spacing.s16),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    GlorianaIconButton(
      Res.drawable.ic_chevron_left,
      stringResource(Res.string.greeting_previous),
      { step(-1) },
      enabled = position > 0,
      size = stepSize,
      kind = IconButtonKind.Outlined,
    )
    GlorianaButton(
      stringResource(Res.string.greeting_use),
      onUse,
      Modifier.weight(1f),
      kind = ButtonKind.Primary,
      icon = Res.drawable.ic_check_20,
    )
    GlorianaIconButton(
      Res.drawable.ic_chevron_right,
      stringResource(Res.string.greeting_next),
      { step(1) },
      enabled = position < last,
      size = stepSize,
      kind = IconButtonKind.Outlined,
    )
  }
}
