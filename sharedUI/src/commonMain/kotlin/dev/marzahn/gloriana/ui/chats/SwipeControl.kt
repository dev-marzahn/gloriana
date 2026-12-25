package dev.marzahn.gloriana.ui.chats

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
import dev.marzahn.gloriana.ui.components.IconButtonRow
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add
import dev.marzahn.gloriana.ui.resources.ic_chevron_left
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.message_not_while_reply
import dev.marzahn.gloriana.ui.resources.swipe_count
import dev.marzahn.gloriana.ui.resources.swipe_count_spoken
import dev.marzahn.gloriana.ui.resources.swipe_new
import dev.marzahn.gloriana.ui.resources.swipe_next
import dev.marzahn.gloriana.ui.resources.swipe_previous
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

internal val RowButtonSize = 32.dp
private const val TABULAR_FIGURES = "tnum"

internal enum class SwipeStep { Previous, Next }

internal class SwipeMoves(
  private val message: ShownMessage,
  private val control: SwipeControlMode,
  private val context: BubbleContext,
  switchable: Boolean,
) {
  val swipe: ShownSwipe get() = message.swipe
  private val switchable = switchable && !message.beingWritten
  val makesNew: Boolean get() = control.canMakeNew && !swipe.hasNext

  fun can(step: SwipeStep): Boolean = switchable && when (step) {
    SwipeStep.Previous -> swipe.hasPrevious
    SwipeStep.Next -> swipe.hasNext || (makesNew && !context.page.generating)
  }

  fun take(step: SwipeStep) {
    if (!can(step)) return
    val intent = when {
      step == SwipeStep.Previous -> MessageIntent.ShowSwipe(message.id, swipe.index - 1)
      swipe.hasNext -> MessageIntent.ShowSwipe(message.id, swipe.index + 1)
      else -> MessageIntent.NewSwipe(message.id)
    }
    context.actions.chat.on(intent)
  }
}

@Composable
internal fun SwipeControl(moves: SwipeMoves) {
  IconButtonRow(minHeight = RowButtonSize) {
    SwipeControlItems(moves)
  }
}

@Composable
internal fun SwipeControlItems(moves: SwipeMoves) {
  val colors = GlorianaTheme.colors
  val swipe = moves.swipe
  val spoken = stringResource(Res.string.swipe_count_spoken, swipe.number, swipe.count)
  GlorianaIconButton(
    Res.drawable.ic_chevron_left,
    stringResource(Res.string.swipe_previous),
    { moves.take(SwipeStep.Previous) },
    enabled = moves.can(SwipeStep.Previous),
    size = RowButtonSize,
  )
  Text(
    stringResource(Res.string.swipe_count, swipe.number, swipe.count),
    Modifier.clearAndSetSemantics {
      contentDescription = spoken
      liveRegion = LiveRegionMode.Polite
    },
    style = GlorianaTheme.type.material.labelMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
    color = colors.textMuted,
  )
  NextButton(moves)
}

@Composable
private fun NextButton(moves: SwipeMoves) {
  val label = stringResource(if (moves.makesNew) Res.string.swipe_new else Res.string.swipe_next)
  val icon = if (moves.makesNew) Res.drawable.ic_add else Res.drawable.ic_chevron_right
  val button = @Composable {
    GlorianaIconButton(
      icon,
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
