package dev.marzahn.gloriana.ui.lists

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.lookShadow
import kotlin.uuid.Uuid

internal class RowOrder(
  private val list: ReorderableList,
  override val arranged: List<Uuid>,
  private val names: Map<Uuid, String>,
  private val settle: AnimationSpec<Float>,
) : RowMoves<Uuid> {
  override val lift: RowLift<Uuid> get() = list.lift

  val active: Boolean get() = list.active

  val notMoved: NotMoved? get() = list.notMoved

  fun keyOf(id: Uuid): Any = list.keyOf(id)

  override fun name(key: Uuid): String = names[key].orEmpty()

  override fun move(key: Uuid, step: Step) {
    arranged.stepped(key, step)?.let { moved(it, key) }
  }

  override fun drop() {
    lift.drop(settle)?.let { moved(it.order, it.key) }
  }

  fun dismiss() = list.moves.dismiss()

  private fun moved(order: List<Uuid>, id: Uuid) = list.moves.move(order, id, name(id))
}

@Composable
internal fun FollowArrangedOrder(rows: RowOrder) {
  val lift = rows.lift
  LaunchedEffect(lift, rows.arranged) { lift.arrangedChanged() }
  ScrollWhileDragging(lift)
}

@Composable
internal fun <K> liftedLook(lift: RowLift<K>, key: K): Modifier {
  val raised by animateFloatAsState(if (lift.lifted == key) 1f else 0f, GlorianaTheme.motion.standard.tween())
  val elevated = GlorianaTheme.shadows.elevated
  val shape = GlorianaTheme.shapes.control
  return Modifier
    .lookShadow(elevated.copy(elevation = elevated.elevation * raised), shape)
    .background(GlorianaTheme.colors.raised.copy(alpha = raised), shape)
}

internal fun <K> RowLift<K>.followsFinger(key: K): Boolean = (lifted == key && !byKeys) || settling == key

internal fun <K> RowLift<K>.fingerPlacement(key: K): Modifier =
  Modifier.zIndex(1f).graphicsLayer { translationY = translation(key) }

@Composable
internal fun LazyItemScope.reorderRow(rows: RowOrder, id: Uuid): Modifier {
  val lift = rows.lift
  val actions = moveActions(rows, id)
  val placement = if (lift.followsFinger(id)) lift.fingerPlacement(id) else listMotion()
  val pointer = if (rows.active) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier
  return placement
    .then(liftedLook(lift, id))
    .then(pointer)
    .semantics { customActions = actions }
}

@Composable
internal fun HandleThenAvatar(rows: RowOrder, id: Uuid, modifier: Modifier = Modifier, avatar: @Composable () -> Unit) {
  val motion = GlorianaTheme.motion
  Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    AnimatedVisibility(
      rows.active,
      enter = fadeIn(motion.standard.tween()) + expandHorizontally(motion.standard.tween()),
      exit = fadeOut(motion.standard.tween()) + shrinkHorizontally(motion.standard.tween()),
    ) { ReorderCue(rows, id) }
    avatar()
  }
}
