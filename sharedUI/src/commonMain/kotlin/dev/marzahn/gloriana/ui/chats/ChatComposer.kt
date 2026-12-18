package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.ClearFocusWhenImeCloses
import dev.marzahn.gloriana.ui.components.LocalFocusPresses
import dev.marzahn.gloriana.ui.components.claimFocusPress
import dev.marzahn.gloriana.ui.components.rememberClearFocus
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.composer_hint_line
import dev.marzahn.gloriana.ui.resources.composer_hint_send
import dev.marzahn.gloriana.ui.resources.composer_placeholder
import dev.marzahn.gloriana.ui.resources.composer_send
import dev.marzahn.gloriana.ui.resources.composer_stop
import dev.marzahn.gloriana.ui.resources.ic_arrow_upward
import dev.marzahn.gloriana.ui.resources.ic_stop
import dev.marzahn.gloriana.ui.resources.impersonate_placeholder
import dev.marzahn.gloriana.ui.resources.improve_writing_placeholder
import dev.marzahn.gloriana.ui.resources.improve_writing_semantics
import dev.marzahn.gloriana.ui.theme.DISABLED_ALPHA
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.lookShadow
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

internal expect val enterSends: Boolean

private const val MAX_LINES = 6
private val SendSize = 40.dp
private val SendSizeExpanded = 36.dp
private val SendIconSize = 20.dp
private val KeyHintGap = 4.dp
internal const val COMPOSER_FIELD_TAG = "composerField"

class ComposerActions(
  val onSend: () -> Unit,
  val onStop: () -> Unit,
  val onAddShortcuts: () -> Unit,
  val onImpersonate: () -> Unit,
  val beforeInsert: (() -> Unit) -> Unit,
  val onImproveWriting: () -> Unit,
) {
  fun beforeSend(first: () -> Unit) = ComposerActions(
    onSend = {
      first()
      onSend()
    },
    onStop = onStop,
    onAddShortcuts = onAddShortcuts,
    onImpersonate = onImpersonate,
    beforeInsert = beforeInsert,
    onImproveWriting = onImproveWriting,
  )
}

enum class ComposerButton { Send, Stop, Disabled }

@Composable
internal fun ChatComposer(
  input: ComposerInput,
  button: ComposerButton,
  impersonate: Impersonate,
  improveWriting: ImproveWritingState,
  actions: ComposerActions,
  sendOnEnter: Boolean,
  modifier: Modifier = Modifier,
  edgePadding: Dp = GlorianaTheme.gutter,
  above: @Composable () -> Unit = {},
) {
  val spacing = GlorianaTheme.spacing
  val draft = input.draft
  val interaction = remember { MutableInteractionSource() }
  val beforeInsert by rememberUpdatedState(actions.beforeInsert)
  val insertion = remember(draft) { Insertion(draft) { insert -> beforeInsert(insert) } }
  val window = LocalWindowInfo.current
  val keyboard = LocalSoftwareKeyboardController.current
  LaunchedEffect(insertion, window, keyboard) { insertion.focusFieldWhenAsked(window, keyboard) }
  LaunchedEffect(insertion) { insertion.keepSelectionWhileFocused() }
  LaunchedEffect(insertion, input.focusAsks) { input.focusAsks.collect { insertion.askFocus() } }
  val barEdgeGap = GlorianaTheme.widthClass.gapPast(ShortcutControlSize, spacing.s8, ShortcutBarMinHeight)
  Column(modifier.fillMaxWidth().padding(bottom = barEdgeGap)) {
    Column(
      Modifier.padding(horizontal = edgePadding),
      verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
      above()
      Column {
        ComposerBox(draft, button, actions, interaction, insertion, impersonate, improveWriting, sendOnEnter)
        if (sendOnEnter) {
          KeyHints(Modifier.padding(horizontal = spacing.s16, vertical = KeyHintGap))
        } else {
          Spacer(Modifier.height(barEdgeGap))
        }
      }
    }
    Box(Modifier.claimFocusPress(LocalFocusPresses.current)) {
      ShortcutBar(
        input.shortcuts,
        insertion,
        impersonate,
        improveWriting,
        draft.text.isNotBlank(),
        actions,
        edgePadding = edgePadding,
      )
    }
  }
}

@Composable
private fun ComposerBox(
  draft: TextFieldState,
  button: ComposerButton,
  actions: ComposerActions,
  interaction: MutableInteractionSource,
  insertion: Insertion,
  impersonate: Impersonate,
  improveWriting: ImproveWritingState,
  sendOnEnter: Boolean,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.panel
  val improving = improveWriting == ImproveWritingState.Writing
  val placeholder = when {
    improving -> stringResource(Res.string.improve_writing_placeholder)
    impersonate.state == ImpersonateState.Writing ->
      stringResource(Res.string.impersonate_placeholder, impersonate.persona)
    else -> stringResource(Res.string.composer_placeholder)
  }
  val stateSemantics = if (improving) stringResource(Res.string.improve_writing_semantics) else null
  val focused by interaction.collectIsFocusedAsState()
  ClearFocusWhenImeCloses(focused)
  val canSend = button == ComposerButton.Send && draft.text.isNotBlank()
  Row(
    modifier
      .fillMaxWidth()
      .claimFocusPress(LocalFocusPresses.current)
      .testTag(COMPOSER_FIELD_TAG)
      .lookShadow(GlorianaTheme.shadows.soft, shape)
      .background(colors.raised, shape)
      .border(if (focused) 2.dp else 1.dp, if (focused) colors.accent else colors.borderStrong, shape)
      .padding(start = spacing.s16, end = spacing.s8, top = spacing.s8, bottom = spacing.s8),
    verticalAlignment = Alignment.Bottom,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    ComposerField(
      draft,
      ComposerFieldLook(
        placeholder,
        readOnly = impersonate.state == ImpersonateState.Writing || improving,
        sendOnEnter,
        stateSemantics,
      ),
      actions,
      canSend,
      interaction,
      Modifier
        .weight(1f)
        .align(Alignment.CenterVertically)
        .focusRequester(insertion.focus)
        .onFocusChanged { insertion.focusChanged(it.isFocused) },
    )
    when (button) {
      ComposerButton.Stop -> RoundButton(ComposerButton.Stop, enabled = true, actions.onStop)
      ComposerButton.Send, ComposerButton.Disabled -> RoundButton(
        ComposerButton.Send,
        enabled = canSend,
        actions.onSend,
      )
    }
  }
}

private class ComposerFieldLook(
  val placeholder: String,
  val readOnly: Boolean,
  val sendOnEnter: Boolean,
  val stateDescription: String? = null,
)

@Composable
private fun ComposerField(
  draft: TextFieldState,
  look: ComposerFieldLook,
  actions: ComposerActions,
  canSend: Boolean,
  interaction: MutableInteractionSource,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val style = GlorianaTheme.type.material.bodyLarge.copy(color = colors.text)
  val clearFocus = rememberClearFocus()
  val fieldModifier = if (look.stateDescription != null) {
    modifier.semantics { stateDescription = look.stateDescription }
  } else {
    modifier
  }
  BasicTextField(
    draft,
    fieldModifier.onPreviewKeyEvent { event ->
      if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
        clearFocus()
        return@onPreviewKeyEvent true
      }
      val sends = look.sendOnEnter && event.key == Key.Enter && !event.isShiftPressed
      if (!sends || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent sends
      if (canSend) actions.onSend()
      true
    },
    readOnly = look.readOnly,
    textStyle = style,
    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = MAX_LINES),
    cursorBrush = SolidColor(colors.accent),
    interactionSource = interaction,
    decorator = { field ->
      Box {
        if (draft.text.isEmpty()) {
          Text(look.placeholder, style = style.copy(color = colors.textSubtle))
        }
        field()
      }
    },
  )
}

@Composable
private fun RoundButton(
  kind: ComposerButton,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.pill
  val stop = kind == ComposerButton.Stop
  val label = stringResource(if (stop) Res.string.composer_stop else Res.string.composer_send)
  val side = if (GlorianaTheme.widthClass == WidthClass.Expanded) SendSizeExpanded else SendSize
  val alpha = if (enabled) 1f else DISABLED_ALPHA
  val frame = if (stop) {
    Modifier
      .lookShadow(GlorianaTheme.shadows.soft, shape)
      .background(colors.raised, shape)
      .border(1.dp, colors.borderStrong, shape)
  } else {
    Modifier.background(colors.accent.copy(alpha = alpha), shape)
  }
  Box(
    modifier
      .size(side)
      .then(frame)
      .focusProperties { canFocus = false }
      .tappable(shape, enabled = enabled, onClick = onClick)
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painterResource(if (stop) Res.drawable.ic_stop else Res.drawable.ic_arrow_upward),
      null,
      Modifier.size(SendIconSize),
      tint = if (stop) colors.text else colors.accentFg.copy(alpha = alpha),
    )
  }
}

@Composable
private fun KeyHints(modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val style = GlorianaTheme.type.material.labelSmall
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12)) {
    Text(stringResource(Res.string.composer_hint_send), style = style, color = colors.textSubtle)
    Text(stringResource(Res.string.composer_hint_line), style = style, color = colors.textSubtle)
  }
}
