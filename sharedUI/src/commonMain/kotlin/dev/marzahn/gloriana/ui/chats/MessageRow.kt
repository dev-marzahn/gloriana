package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import dev.marzahn.gloriana.ui.components.MenuGroup
import dev.marzahn.gloriana.ui.components.isCommandPressed
import dev.marzahn.gloriana.ui.components.isPress
import dev.marzahn.gloriana.ui.components.rememberClearFocus
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_check_circle_filled_20
import dev.marzahn.gloriana.ui.resources.ic_radio_button_unchecked_20
import dev.marzahn.gloriana.ui.resources.message_not_selected
import dev.marzahn.gloriana.ui.resources.message_selected
import dev.marzahn.gloriana.ui.resources.message_show_actions
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val MarkColumn = 40.dp
private val MarkSize = 24.dp
private enum class MessageKey { Menu, Copy, Previous, Next }

@Composable
internal fun MessageRow(message: ShownMessage, context: BubbleContext, modifier: Modifier = Modifier) {
  val selection = context.work.selection
  val selected = selection?.ids?.contains(message.id) == true
  Row(
    modifier
      .fillMaxWidth()
      .then(
        if (selection != null) {
          Modifier.selectionToggle(message.id, selected, context.actions.on)
        } else {
          Modifier
        },
      ),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    AnimatedVisibility(
      selection != null,
      enter = expandHorizontally(GlorianaTheme.motion.spatial.default.spec()),
      exit = shrinkHorizontally(GlorianaTheme.motion.spatial.default.spec()),
    ) {
      SelectionMark(selected)
    }
    MessageColumn(message, context, selected, Modifier.weight(1f))
  }
}

@Composable
private fun Modifier.selectionToggle(id: Uuid, selected: Boolean, on: (MessageIntent) -> Unit): Modifier {
  val state = stringResource(if (selected) Res.string.message_selected else Res.string.message_not_selected)
  var shiftHeld by remember { mutableStateOf(false) }
  val toggle = { on(MessageIntent.Toggle(id)) }
  val click = { on(if (shiftHeld) MessageIntent.SelectThrough(id) else MessageIntent.Toggle(id)) }
  return this
    .pointerInput(id) {
      awaitPointerEventScope {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          if (event.type == PointerEventType.Press) shiftHeld = event.keyboardModifiers.isShiftPressed
          awaitPointerEvent(PointerEventPass.Final)
          if (event.type == PointerEventType.Release) shiftHeld = false
        }
      }
    }
    .combinedClickable(interactionSource = null, indication = null, onLongClick = toggle, onClick = click)
    .onKeyEvent { event ->
      val space = event.isPress(Key.Spacebar)
      if (space) toggle()
      space
    }
    .semantics(mergeDescendants = true) {
      role = Role.Checkbox
      toggleableState = ToggleableState(selected)
      stateDescription = state
    }
}

@Composable
private fun SelectionMark(selected: Boolean) {
  val colors = GlorianaTheme.colors
  val mark = if (selected) Res.drawable.ic_check_circle_filled_20 else Res.drawable.ic_radio_button_unchecked_20
  Box(Modifier.width(MarkColumn), contentAlignment = Alignment.CenterStart) {
    val tint = if (selected) colors.accent else colors.textSubtle
    Icon(painterResource(mark), null, Modifier.size(MarkSize), tint = tint)
  }
}

@Composable
private fun MessageColumn(
  message: ShownMessage,
  context: BubbleContext,
  selected: Boolean,
  modifier: Modifier = Modifier,
) {
  val editing = context.work.editing?.takeIf { it.id == message.id }
  val acting = context.work.selection == null && editing == null
  val moves = message.swipeControl?.let { SwipeMoves(message, it, context, switchable = acting) }
  val rendered = rememberRenderedMessage(message, context)
  val menu = rememberMessageRowMenu(if (acting) messageMenu(message, context, rendered) else emptyList())
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  var focusedWithin by remember { mutableStateOf(false) }
  val reached = hovered || focusedWithin || menu.moreOpen
  val end = UserEnd.of(message.byUser && acting && showsMoreOnReach(reached), context.leftUnanswered(message))
  val side = if (message.byUser) Alignment.End else Alignment.Start
  Column(
    modifier
      .zIndex(if (end.moreUnderBubble) 1f else 0f)
      .hoverable(hover)
      .onFocusChanged { focusedWithin = it.hasFocus },
    horizontalAlignment = side,
    verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    Column(
      horizontalAlignment = side,
      verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      val gestures = if (acting) Modifier.bubbleGestures(message, context, menu, moves) else Modifier
      BubbleWithMenu(menu, end) {
        MessageBubble(message, rendered, context, selected, editing, gestures)
      }
      if (acting && !message.byUser) {
        ReplyFooter(moves, menu, showMore = message.id == context.latestCharacterMessageId)
      }
    }
    UnderMessage(message, context, menu, end)
  }
}

@Composable
private fun rememberMessageRowMenu(groups: List<MenuGroup>): RowMenu {
  var menuAt by remember { mutableStateOf<MenuPlace?>(null) }
  val clearFocus = rememberClearFocus()
  val keyboard = LocalSoftwareKeyboardController.current
  return RowMenu(groups, menuAt) { next ->
    if (next != null && menuAt == null) {
      clearFocus()
      keyboard?.hide()
    }
    menuAt = next
  }
}

@Composable
private fun Modifier.bubbleGestures(
  message: ShownMessage,
  context: BubbleContext,
  menu: RowMenu,
  moves: SwipeMoves?,
): Modifier {
  val haptics = LocalHapticFeedback.current
  val press = remember { MutableInteractionSource() }
  var height by remember { mutableIntStateOf(0) }
  val current by rememberUpdatedState(menu)
  val on by rememberUpdatedState(context.actions.on)
  val showActions = stringResource(Res.string.message_show_actions)
  val direction = LocalLayoutDirection.current
  val open = { place: MenuPlace -> current.moveTo(place) }
  val openBelow = { open(MenuPlace.At(IntOffset(0, height))) }
  return this
    .onSizeChanged { height = it.height }
    .mouseClicks(message.id, open) { on(it) }
    .pointerInput(message.id) {
      detectTapGestures(
        onPress = { point -> press.pressAt(point, ::tryAwaitRelease) },
        onLongPress = { point ->
          haptics.performHapticFeedback(HapticFeedbackType.LongPress)
          open(MenuPlace.At(point.round()))
        },
      )
    }
    .indication(press, GlorianaIndication(bubbleShape(message)))
    .focusable(interactionSource = press)
    .onKeyEvent { event ->
      when (event.messageKey(direction)) {
        MessageKey.Menu -> openBelow()
        MessageKey.Copy -> context.copy(message)
        MessageKey.Previous -> return@onKeyEvent moves?.take(SwipeStep.Previous) != null
        MessageKey.Next -> return@onKeyEvent moves?.take(SwipeStep.Next) != null
        null -> return@onKeyEvent false
      }
      true
    }
    .semantics(mergeDescendants = true) {
      onLongClick(showActions) {
        openBelow()
        true
      }
      customActions = menu.items.asCustomActions()
    }
}

private suspend fun MutableInteractionSource.pressAt(point: Offset, released: suspend () -> Boolean) {
  val pressing = PressInteraction.Press(point)
  emit(pressing)
  emit(if (released()) PressInteraction.Release(pressing) else PressInteraction.Cancel(pressing))
}

private fun Modifier.mouseClicks(id: Uuid, open: (MenuPlace) -> Unit, on: (MessageIntent) -> Unit): Modifier =
  pointerInput(id) {
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val click = event.changes.firstOrNull { it.type == PointerType.Mouse }
        if (event.type == PointerEventType.Press && click != null && event.clicked(click, id, open, on)) click.consume()
      }
    }
  }

private fun PointerEvent.clicked(
  click: PointerInputChange,
  id: Uuid,
  open: (MenuPlace) -> Unit,
  on: (MessageIntent) -> Unit,
): Boolean {
  when {
    buttons.isSecondaryPressed -> open(MenuPlace.At(click.position.round()))
    keyboardModifiers.isShiftPressed -> on(MessageIntent.SelectThrough(id))
    keyboardModifiers.isCommandPressed -> on(MessageIntent.Toggle(id))
    else -> return false
  }
  return true
}

@Composable
private fun bubbleShape(message: ShownMessage): Shape =
  if (message.byUser) GlorianaTheme.chat.userBubble.shape else GlorianaTheme.chat.characterBubble.shape

private fun KeyEvent.messageKey(direction: LayoutDirection): MessageKey? {
  val towardStart = if (direction == LayoutDirection.Ltr) Key.DirectionLeft else Key.DirectionRight
  val towardEnd = if (direction == LayoutDirection.Ltr) Key.DirectionRight else Key.DirectionLeft
  return when {
    isPress(Key.Enter) || isPress(Key.Menu) || (isPress(Key.F10) && isShiftPressed) -> MessageKey.Menu
    isPress(Key.C) && isCommandPressed -> MessageKey.Copy
    isPress(towardStart) -> MessageKey.Previous
    isPress(towardEnd) -> MessageKey.Next
    else -> null
  }
}
