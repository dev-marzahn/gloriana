package dev.marzahn.gloriana.ui.chats

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_chevron_left
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.message_not_while_reply
import dev.marzahn.gloriana.ui.resources.swipe_count
import dev.marzahn.gloriana.ui.resources.swipe_count_spoken
import dev.marzahn.gloriana.ui.resources.swipe_new
import dev.marzahn.gloriana.ui.resources.swipe_next
import dev.marzahn.gloriana.ui.resources.swipe_previous
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

internal val RowButtonSize = 32.dp
private const val SWITCH_SHARE = 0.3f
private const val END_RESISTANCE = 3f
private val FlingSpeedPerSecond = 400.dp
private const val TABULAR_FIGURES = "tnum"

internal enum class SwipeStep { Previous, Next }

internal class SwipeMoves(
  private val message: ShownMessage,
  private val place: SwipePlace,
  private val context: BubbleContext,
  switchable: Boolean,
) {
  private val switchable = switchable && !message.beingWritten
  val makesNew: Boolean get() = place.onLatest && !place.hasNext

  fun can(step: SwipeStep): Boolean = switchable && when (step) {
    SwipeStep.Previous -> place.hasPrevious
    SwipeStep.Next -> place.hasNext || (makesNew && !context.page.generating)
  }

  fun take(step: SwipeStep) {
    if (!can(step)) return
    val intent = when {
      step == SwipeStep.Previous -> MessageIntent.ShowSwipe(message.id, place.index - 1)
      place.hasNext -> MessageIntent.ShowSwipe(message.id, place.index + 1)
      else -> MessageIntent.NewSwipe(message.id)
    }
    context.actions.on(intent)
  }
}

@Composable
internal fun SwipeControl(place: SwipePlace, moves: SwipeMoves) {
  val colors = GlorianaTheme.colors
  val spoken = stringResource(Res.string.swipe_count_spoken, place.number, place.count)
  Row(verticalAlignment = Alignment.CenterVertically) {
    GlorianaIconButton(
      Res.drawable.ic_chevron_left,
      stringResource(Res.string.swipe_previous),
      { moves.take(SwipeStep.Previous) },
      enabled = moves.can(SwipeStep.Previous),
      size = RowButtonSize,
    )
    Text(
      stringResource(Res.string.swipe_count, place.number, place.count),
      Modifier.clearAndSetSemantics {
        contentDescription = spoken
        liveRegion = LiveRegionMode.Polite
      },
      style = GlorianaTheme.type.material.labelMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
      color = colors.textMuted,
    )
    NextButton(moves)
  }
}

@Composable
private fun NextButton(moves: SwipeMoves) {
  val label = stringResource(if (moves.makesNew) Res.string.swipe_new else Res.string.swipe_next)
  val button = @Composable {
    GlorianaIconButton(
      Res.drawable.ic_chevron_right,
      label,
      { moves.take(SwipeStep.Next) },
      enabled = moves.can(SwipeStep.Next),
      size = RowButtonSize,
    )
  }
  if (!moves.makesNew) return button()
  val tooltip = if (moves.can(SwipeStep.Next)) label else stringResource(Res.string.message_not_while_reply)
  GlorianaTooltip(tooltip) { button() }
}

@Composable
internal fun Modifier.swipeDrag(moves: SwipeMoves?): Modifier {
  val currentMoves by rememberUpdatedState(moves)
  var dragged by remember { mutableFloatStateOf(0f) }
  var settling by remember { mutableStateOf<Job?>(null) }
  val scope = rememberCoroutineScope()
  var width by remember { mutableIntStateOf(0) }
  val towardStartSign = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -1 else 1
  val flingSpeed = with(LocalDensity.current) { FlingSpeedPerSecond.toPx() }
  val settle = GlorianaTheme.motion.standard.tween<Float>()
  fun stepToward(distance: Float) = if (distance * towardStartSign > 0) SwipeStep.Next else SwipeStep.Previous
  val state = rememberDraggableState { delta ->
    val moving = currentMoves ?: return@rememberDraggableState
    val next = dragged + delta
    val free = next == 0f || moving.can(stepToward(next))
    dragged = if (free) next else dragged + delta / END_RESISTANCE
  }
  return this
    .onSizeChanged { width = it.width }
    .draggable(
      state,
      Orientation.Horizontal,
      enabled = moves != null,
      onDragStarted = { settling?.cancel() },
      onDragStopped = { velocity ->
        val travelled = dragged
        val flung = velocity.absoluteValue > flingSpeed && velocity * travelled > 0
        if (travelled.absoluteValue > width * SWITCH_SHARE || flung) currentMoves?.take(stepToward(travelled))
        settling = scope.launch { animate(travelled, 0f, animationSpec = settle) { value, _ -> dragged = value } }
      },
    )
    .offset { IntOffset(dragged.roundToInt(), 0) }
}
