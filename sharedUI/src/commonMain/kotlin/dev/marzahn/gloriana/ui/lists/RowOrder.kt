package dev.marzahn.gloriana.ui.lists

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import dev.marzahn.gloriana.ui.components.listMotion
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.fadeInLayout
import dev.marzahn.gloriana.ui.theme.fadeOutLayout
import dev.marzahn.gloriana.ui.theme.lookShadow
import kotlin.uuid.Uuid

internal class RowOrder(
  private val list: ReorderableList,
  override val arranged: List<Uuid>,
  private val names: Map<Uuid, String>,
  private val settle: AnimationSpec<Float>,
) : RowMoves<Uuid> {
  override val lift: RowLift<Uuid> get() = list.lift

  val handles: RowHandles<Uuid> get() = list.handles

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
internal fun <K> Modifier.liftedLook(lift: RowLift<K>, key: K): Modifier {
  val raised by animateFloatAsState(if (lift.lifted == key) 1f else 0f, GlorianaTheme.motion.fade { fast })
  val elevated = GlorianaTheme.shadows.elevated
  val shape = GlorianaTheme.shapes.control
  return this
    .lookShadow(elevated.copy(elevation = elevated.elevation * raised), shape)
    .background(GlorianaTheme.colors.raised.copy(alpha = raised), shape)
}

internal fun <K> RowLift<K>.followsFinger(key: K): Boolean = (lifted == key && !byKeys) || settling == key

internal fun <K> Modifier.fingerPlacement(lift: RowLift<K>, key: K): Modifier =
  zIndex(1f).graphicsLayer { translationY = lift.translation(key) }

@Composable
internal fun Modifier.reorderRow(scope: LazyItemScope, rows: RowOrder, id: Uuid): Modifier {
  val lift = rows.lift
  val actions = moveActions(rows, id)
  val placement = if (lift.followsFinger(id)) fingerPlacement(lift, id) else listMotion(scope)
  return placement
    .liftedLook(lift, id)
    .semantics { customActions = actions }
}

@Composable
internal fun HandleThenAvatar(rows: RowOrder, id: Uuid, modifier: Modifier = Modifier, avatar: @Composable () -> Unit) {
  val motion = GlorianaTheme.motion
  Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    AnimatedVisibility(
      rows.active,
      enter = motion.fadeInLayout() + expandHorizontally(motion.spatial.default.spec()),
      exit = motion.fadeOutLayout() + shrinkHorizontally(motion.spatial.default.spec()),
    ) {
      val handles = rows.handles
      ReorderCue(
        rows,
        id,
        Modifier.pointerInput(handles, id) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            handles.markPressed(down.id, id)
          }
        },
      )
    }
    avatar()
  }
}
