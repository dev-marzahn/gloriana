package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.text.TextRange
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
import dev.marzahn.gloriana.ui.resources.ic_data_object_20
import dev.marzahn.gloriana.ui.resources.ic_theater_comedy_20
import dev.marzahn.gloriana.ui.resources.impersonate_label
import dev.marzahn.gloriana.ui.resources.message_not_while_reply
import dev.marzahn.gloriana.ui.resources.shortcut_add
import dev.marzahn.gloriana.ui.resources.shortcut_insert_macro
import dev.marzahn.gloriana.ui.resources.shortcut_insert_spoken
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import org.jetbrains.compose.resources.stringResource

private val BarMinHeight = 40.dp
private val MacroButtonSize = 32.dp
private val ShortcutMaxWidth = 160.dp
private val DividerHeight = 20.dp
private val WheelStep = 64.dp

class ComposerInput(
  val draft: TextFieldState,
  val shortcuts: List<ShortcutButton>,
  val focusAsks: Flow<Unit>,
)

enum class ImpersonateState { Ready, Writing, Blocked }

class Impersonate(val persona: String, val state: ImpersonateState)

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

  fun insert(text: String) = beforeInsert {
    val at = if (fieldFocused) draft.selection else selectionWhenLastFocused
    selectionWhenLastFocused = draft.insert(text, at)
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

internal fun TextFieldState.insert(text: String, at: TextRange?): TextRange {
  edit {
    val start = at?.min?.coerceAtMost(length) ?: length
    val end = at?.max?.coerceAtMost(length) ?: length
    replace(start, end, text)
    selection = TextRange(start + text.length)
  }
  return selection
}

@Composable
internal fun ShortcutBar(
  shortcuts: List<ShortcutButton>,
  insertion: Insertion,
  impersonate: Impersonate,
  actions: ComposerActions,
  modifier: Modifier = Modifier,
) {
  var picking by rememberSaveable { mutableStateOf(false) }
  val scroll = rememberScrollState()
  Row(
    modifier
      .fillMaxWidth()
      .heightIn(min = BarMinHeight)
      .wheelScrollsSideways(scroll)
      .horizontalScroll(scroll),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
  ) {
    ImpersonateButton(impersonate, actions.onImpersonate)
    MacroButton { picking = true }
    BarDivider()
    if (shortcuts.isEmpty()) {
      GlorianaButton(
        stringResource(Res.string.shortcut_add),
        actions.onAddShortcuts,
        kind = ButtonKind.Ghost,
        icon = Res.drawable.ic_add_20,
        size = ButtonSize.Small,
      )
    } else {
      shortcuts.forEach { button -> key(button.id) { ShortcutChip(button.fields, insertion::insert) } }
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
      size = MacroButtonSize,
    )
  }
}

@Composable
private fun MacroButton(onClick: () -> Unit) {
  val label = stringResource(Res.string.shortcut_insert_macro)
  GlorianaTooltip(label) { GlorianaIconButton(Res.drawable.ic_data_object_20, label, onClick, size = MacroButtonSize) }
}

@Composable
private fun BarDivider() {
  Box(Modifier.size(1.dp, DividerHeight).background(GlorianaTheme.colors.borderSubtle))
}

@Composable
private fun ShortcutChip(fields: ShortcutFields, onInsert: (String) -> Unit) {
  val start = fields.textOnOneLine
  GlorianaTooltip(start) {
    GlorianaButton(
      fields.label,
      { onInsert(fields.text) },
      Modifier.widthIn(max = ShortcutMaxWidth),
      kind = ButtonKind.Secondary,
      size = ButtonSize.Small,
      stateDescription = start,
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
