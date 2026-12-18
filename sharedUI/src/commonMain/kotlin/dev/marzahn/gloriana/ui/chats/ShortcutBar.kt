package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_auto_fix_high_20
import dev.marzahn.gloriana.ui.resources.ic_data_object_20
import dev.marzahn.gloriana.ui.resources.ic_theater_comedy_20
import dev.marzahn.gloriana.ui.resources.impersonate_label
import dev.marzahn.gloriana.ui.resources.improve_writing_busy_reason
import dev.marzahn.gloriana.ui.resources.improve_writing_empty_reason
import dev.marzahn.gloriana.ui.resources.improve_writing_label
import dev.marzahn.gloriana.ui.resources.message_not_while_reply
import dev.marzahn.gloriana.ui.resources.shortcut_add
import dev.marzahn.gloriana.ui.resources.shortcut_insert_macro
import dev.marzahn.gloriana.ui.resources.shortcut_insert_spoken
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlin.math.abs
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import org.jetbrains.compose.resources.stringResource

internal val ShortcutBarMinHeight = 40.dp
internal val ShortcutControlSize = 32.dp
private val ShortcutMaxWidth = 160.dp
private val DividerHeight = 20.dp
private val WheelStep = 64.dp
internal val EdgeFadeWidth = 32.dp
internal const val SHORTCUT_BAR_TAG = "shortcutBar"

class ComposerInput(
  val draft: TextFieldState,
  val shortcuts: List<ShortcutButton>,
  val focusAsks: Flow<Unit>,
)

enum class ImpersonateState { Ready, Writing, Blocked }

class Impersonate(val persona: String, val state: ImpersonateState)

enum class ImproveWritingState { Ready, Writing, Blocked }

@Stable
internal class Insertion(private val draft: TextFieldState, private val beforeInsert: (() -> Unit) -> Unit) {
  val focus = FocusRequester()
  private var fieldFocused = false
  private var selectionWhenLastFocused: TextRange? = null
  private val focusAsks = Channel<Unit>(Channel.CONFLATED)

  fun focusChanged(focused: Boolean) {
    fieldFocused = focused
    if (focused) selectionWhenLastFocused = draft.selection
  }

  suspend fun keepSelectionWhileFocused() {
    snapshotFlow { draft.selection }.collect { if (fieldFocused) selectionWhenLastFocused = it }
  }

  fun insert(text: String, caretIndex: Int = text.length) = beforeInsert {
    val at = if (fieldFocused) draft.selection else selectionWhenLastFocused
    selectionWhenLastFocused = draft.insert(text, at, caretIndex)
    askFocus()
  }

  fun askFocus() {
    focusAsks.trySend(Unit)
  }

  suspend fun focusFieldWhenAsked(window: WindowInfo, keyboard: SoftwareKeyboardController?) {
    focusAsks.receiveAsFlow().collectLatest {
      snapshotFlow { window.isWindowFocused }.first { it }
      withFrameNanos {}
      focus.requestFocus()
      keyboard?.show()
    }
  }
}

internal fun TextFieldState.insert(text: String, at: TextRange?, caretIndex: Int = text.length): TextRange {
  edit {
    val start = at?.min?.coerceAtMost(length) ?: length
    val end = at?.max?.coerceAtMost(length) ?: length
    replace(start, end, text)
    val clamped = caretIndex.coerceIn(0, text.length)
    val splitsSurrogate =
      clamped in 1 until text.length && text[clamped - 1].isHighSurrogate() && text[clamped].isLowSurrogate()
    selection = TextRange(start + if (splitsSurrogate) clamped + 1 else clamped)
  }
  return selection
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShortcutBar(
  shortcuts: List<ShortcutButton>,
  insertion: Insertion,
  impersonate: Impersonate,
  improveWriting: ImproveWritingState,
  hasDraft: Boolean,
  actions: ComposerActions,
  modifier: Modifier = Modifier,
) {
  var picking by rememberSaveable { mutableStateOf(false) }
  val scroll = rememberScrollState()
  val fadeSpec = if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.standard.tween<Float>()
  val startFade by animateFloatAsState(if (scroll.canScrollBackward) 1f else 0f, fadeSpec, label = "startFade")
  val endFade by animateFloatAsState(if (scroll.canScrollForward) 1f else 0f, fadeSpec, label = "endFade")
  val fadeWidthPx = with(LocalDensity.current) { EdgeFadeWidth.toPx() }
  val clearOfFades = remember(fadeWidthPx) { ClearOfEdgeFades(fadeWidthPx) }
  CompositionLocalProvider(LocalBringIntoViewSpec provides clearOfFades) {
    Row(
      modifier
        .fillMaxWidth()
        .heightIn(min = ShortcutBarMinHeight)
        .testTag(SHORTCUT_BAR_TAG)
        .fadingEdges(EdgeFadeWidth, { startFade }, { endFade })
        .wheelScrollsSideways(scroll)
        .horizontalScroll(scroll),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      BarButtons(shortcuts, insertion, impersonate, improveWriting, hasDraft, actions) { picking = true }
    }
  }
  if (picking) {
    MacroPicker(onDismiss = { picking = false }) { macro ->
      picking = false
      insertion.insert(macro)
    }
  }
}

@Composable
private fun BarButtons(
  shortcuts: List<ShortcutButton>,
  insertion: Insertion,
  impersonate: Impersonate,
  improveWriting: ImproveWritingState,
  hasDraft: Boolean,
  actions: ComposerActions,
  onPickMacro: () -> Unit,
) {
  val improving = improveWriting == ImproveWritingState.Writing
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    ImpersonateButton(impersonate, actions.onImpersonate)
    ImproveWritingButton(improveWriting, hasDraft, actions.onImproveWriting)
    MacroButton(improving, onPickMacro)
    Box(Modifier.size(1.dp, DividerHeight).background(GlorianaTheme.colors.borderSubtle))
  }
  if (shortcuts.isEmpty()) {
    GlorianaButton(
      stringResource(Res.string.shortcut_add),
      actions.onAddShortcuts,
      kind = ButtonKind.Ghost,
      icon = Res.drawable.ic_add_20,
      size = ButtonSize.Small,
    )
  } else {
    shortcuts.forEach { button ->
      key(button.id) { ShortcutChip(button.fields, enabled = !improving, insertion::insert) }
    }
  }
}

private class ClearOfEdgeFades(private val fadeWidth: Float) : BringIntoViewSpec {
  override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
    val leading = offset - fadeWidth
    val trailingPastEnd = offset + size + fadeWidth - containerSize
    val widerThanClearArea = size + 2 * fadeWidth > containerSize
    return when {
      leading >= 0f && trailingPastEnd <= 0f -> 0f
      leading < 0f || widerThanClearArea -> leading
      else -> trailingPastEnd
    }
  }
}

private fun Modifier.fadingEdges(width: Dp, startFade: () -> Float, endFade: () -> Float): Modifier =
  graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
      drawContent()
      val fade = width.toPx()
      val (leftFade, rightFade) = when (layoutDirection) {
        LayoutDirection.Ltr -> startFade() to endFade()
        LayoutDirection.Rtl -> endFade() to startFade()
      }
      fadeOutTowards(rimX = 0f, innerX = fade, amount = leftFade)
      fadeOutTowards(rimX = size.width, innerX = size.width - fade, amount = rightFade)
    }

private fun DrawScope.fadeOutTowards(rimX: Float, innerX: Float, amount: Float) {
  if (amount <= 0f) return
  drawRect(
    Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - amount), Color.Black), startX = rimX, endX = innerX),
    topLeft = Offset(minOf(rimX, innerX), 0f),
    size = Size(abs(innerX - rimX), size.height),
    blendMode = BlendMode.DstIn,
  )
}

@Composable
private fun ImpersonateButton(impersonate: Impersonate, onClick: () -> Unit) {
  val label = stringResource(Res.string.impersonate_label, impersonate.persona)
  val tooltip = if (impersonate.state == ImpersonateState.Blocked) {
    stringResource(Res.string.message_not_while_reply)
  } else {
    label
  }
  GlorianaTooltip(tooltip) {
    GlorianaIconButton(
      Res.drawable.ic_theater_comedy_20,
      label,
      onClick,
      enabled = impersonate.state == ImpersonateState.Ready,
      size = ShortcutControlSize,
    )
  }
}

@Composable
private fun ImproveWritingButton(state: ImproveWritingState, hasDraft: Boolean, onClick: () -> Unit) {
  val enabled = state == ImproveWritingState.Ready && hasDraft
  val label = when {
    state != ImproveWritingState.Ready -> stringResource(Res.string.message_not_while_reply)
    !hasDraft -> stringResource(Res.string.improve_writing_empty_reason)
    else -> stringResource(Res.string.improve_writing_label)
  }
  GlorianaTooltip(label) {
    GlorianaIconButton(
      Res.drawable.ic_auto_fix_high_20,
      label,
      onClick,
      enabled = enabled,
      size = ShortcutControlSize,
    )
  }
}

@Composable
private fun MacroButton(improving: Boolean, onClick: () -> Unit) {
  val label = stringResource(
    if (improving) Res.string.improve_writing_busy_reason else Res.string.shortcut_insert_macro,
  )
  GlorianaTooltip(label) {
    GlorianaIconButton(
      Res.drawable.ic_data_object_20,
      label,
      onClick,
      enabled = !improving,
      size = ShortcutControlSize,
    )
  }
}

@Composable
private fun ShortcutChip(fields: ShortcutFields, enabled: Boolean, onInsert: (String, Int) -> Unit) {
  val start = fields.textOnOneLine
  val reason = if (enabled) start else stringResource(Res.string.improve_writing_busy_reason)
  GlorianaTooltip(reason) {
    GlorianaButton(
      fields.label,
      { onInsert(fields.text, fields.caretIndex) },
      Modifier.widthIn(max = ShortcutMaxWidth),
      kind = ButtonKind.Secondary,
      size = ButtonSize.Small,
      enabled = enabled,
      stateDescription = reason,
      spokenLabel = stringResource(Res.string.shortcut_insert_spoken, fields.label),
      labelLines = 1,
    )
  }
}

private fun Modifier.wheelScrollsSideways(scroll: ScrollState): Modifier = pointerInput(scroll) {
  val step = WheelStep.toPx()
  awaitPointerEventScope {
    while (true) {
      awaitPointerEvent().plainVerticalWheel()?.let { change ->
        scroll.dispatchRawDelta(change.scrollDelta.y * step)
        change.consume()
      }
    }
  }
}

private fun PointerEvent.plainVerticalWheel(): PointerInputChange? =
  changes.firstOrNull()?.takeIf { change ->
    type == PointerEventType.Scroll && !change.isConsumed &&
      change.scrollDelta.x == 0f && change.scrollDelta.y != 0f
  }
