package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
import dev.marzahn.gloriana.ui.components.IconButtonRow
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add_20
import dev.marzahn.gloriana.ui.resources.ic_auto_fix_high_20
import dev.marzahn.gloriana.ui.resources.ic_ink_pen_20
import dev.marzahn.gloriana.ui.resources.impersonate_button
import dev.marzahn.gloriana.ui.resources.improve_writing_busy_reason
import dev.marzahn.gloriana.ui.resources.improve_writing_empty_reason
import dev.marzahn.gloriana.ui.resources.improve_writing_label
import dev.marzahn.gloriana.ui.resources.message_not_while_reply
import dev.marzahn.gloriana.ui.resources.shortcut_add
import dev.marzahn.gloriana.ui.resources.shortcut_insert_spoken
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import org.jetbrains.compose.resources.stringResource

internal val ShortcutBarMinHeight = 40.dp
internal val ShortcutControlSize = 32.dp
private val ShortcutMaxWidth = 120.dp
private val DividerHeight = 20.dp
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

  fun insert(text: String, caretIndex: Int) = beforeInsert {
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

internal fun TextFieldState.insert(text: String, at: TextRange?, caretIndex: Int): TextRange {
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
  edgePadding: Dp = 0.dp,
) {
  val scroll = rememberScrollState()
  val fadeSpec = if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.standard.tween<Float>()
  val startFade by animateFloatAsState(if (scroll.canScrollBackward) 1f else 0f, fadeSpec, label = "startFade")
  val endFade by animateFloatAsState(if (scroll.canScrollForward) 1f else 0f, fadeSpec, label = "endFade")
  val fadeWidthPx = with(LocalDensity.current) { EdgeFadeWidth.toPx() }
  val clearOfFades = remember(fadeWidthPx) { ClearOfEdgeFades(fadeWidthPx) }
  val minHeight = GlorianaTheme.widthClass.targetBox(ShortcutBarMinHeight)
  CompositionLocalProvider(LocalBringIntoViewSpec provides clearOfFades) {
    Row(
      modifier
        .fillMaxWidth()
        .heightIn(min = minHeight)
        .testTag(SHORTCUT_BAR_TAG)
        .fadingEdges(EdgeFadeWidth, { startFade }, { endFade })
        .wheelScrollsSideways(scroll)
        .horizontalScroll(scroll)
        .padding(horizontal = edgePadding),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButtonRow(minHeight = ShortcutControlSize, spacing = 0.dp) {
        ImpersonateButton(impersonate, actions.onImpersonate)
        ImproveWritingButton(improveWriting, hasDraft, actions.onImproveWriting)
      }
      BarDivider()
      UserShortcuts(shortcuts, insertion, improving = improveWriting == ImproveWritingState.Writing, actions)
    }
  }
}

@Composable
private fun UserShortcuts(
  shortcuts: List<ShortcutButton>,
  insertion: Insertion,
  improving: Boolean,
  actions: ComposerActions,
) {
  if (shortcuts.isEmpty()) {
    GlorianaButton(
      stringResource(Res.string.shortcut_add),
      actions.onAddShortcuts,
      kind = ButtonKind.Ghost,
      icon = Res.drawable.ic_add_20,
      size = ButtonSize.Small,
    )
  } else {
    Row(
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s4),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      shortcuts.forEach { button ->
        key(button.id) { ShortcutChip(button.fields, enabled = !improving, insertion::insert) }
      }
    }
  }
}

@Composable
private fun ImpersonateButton(impersonate: Impersonate, onClick: () -> Unit) {
  val label = stringResource(Res.string.impersonate_button)
  val tooltip = if (impersonate.state == ImpersonateState.Blocked) {
    stringResource(Res.string.message_not_while_reply)
  } else {
    label
  }
  GlorianaTooltip(tooltip) {
    GlorianaIconButton(
      Res.drawable.ic_ink_pen_20,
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
private fun BarDivider() {
  val spacing = GlorianaTheme.spacing
  Box(
    Modifier
      .padding(start = spacing.s8, end = spacing.s6)
      .size(1.dp, DividerHeight)
      .background(GlorianaTheme.colors.borderSubtle),
  )
}

@Composable
private fun ShortcutChip(fields: ShortcutFields, enabled: Boolean, onInsert: (String, Int) -> Unit) {
  val description = if (enabled) fields.textOnOneLine else stringResource(Res.string.improve_writing_busy_reason)
  GlorianaTooltip(description, singleLine = enabled) {
    GlorianaButton(
      fields.label,
      { onInsert(fields.text, fields.caretIndex) },
      Modifier.widthIn(max = ShortcutMaxWidth),
      kind = ButtonKind.Secondary,
      size = ButtonSize.ExtraSmall,
      enabled = enabled,
      stateDescription = description,
      spokenLabel = stringResource(Res.string.shortcut_insert_spoken, fields.label),
      labelLines = 1,
    )
  }
}
