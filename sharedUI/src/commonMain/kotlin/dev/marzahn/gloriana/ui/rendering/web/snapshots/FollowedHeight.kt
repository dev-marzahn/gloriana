package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import dev.marzahn.gloriana.ui.rendering.web.SectionMoveAnchor
import dev.marzahn.gloriana.ui.rendering.web.SectionMoving
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun Modifier.followHeight(spec: FiniteAnimationSpec<Int>?, anchor: SectionMoveAnchor): Modifier =
  clipToBounds() then FollowedHeightElement(spec, anchor)

private data class FollowedHeightElement(
  val spec: FiniteAnimationSpec<Int>?,
  val anchor: SectionMoveAnchor,
) : ModifierNodeElement<FollowedHeightNode>() {
  override fun create() = FollowedHeightNode(spec, SectionMoving(anchor))

  override fun update(node: FollowedHeightNode) {
    node.spec = spec
    node.moving.anchor = anchor
  }
}

private class FollowedHeightNode(
  var spec: FiniteAnimationSpec<Int>?,
  val moving: SectionMoving,
) : Modifier.Node(), LayoutModifierNode {
  private var shown: Animatable<Int, AnimationVector1D>? = null
  private var target = 0
  private var lookaheadLeads = false
  private var following: Job? = null

  override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
    val content = measurable.measure(constraints)
    if (isLookingAhead) lookaheadLeads = true
    val setsTarget = isLookingAhead || !lookaheadLeads
    val height = constraints.constrainHeight(heightFor(content.height, setsTarget))
    return layout(content.width, height) { content.place(0, 0) }
  }

  override fun onDetach() {
    moving.end()
  }

  private fun heightFor(next: Int, setsTarget: Boolean): Int {
    val current = shown ?: return next.also {
      target = next
      shown = Animatable(next, Int.VectorConverter)
    }
    if (setsTarget && next != target) {
      target = next
      follow(current, next)
    }
    return current.value
  }

  private fun follow(height: Animatable<Int, AnimationVector1D>, next: Int) {
    following?.cancel()
    val spec = spec
    following = coroutineScope.launch {
      val move = moving.start(height.value)
      try {
        height.updateBounds(lowerBound = next.takeIf { next < height.value })
        if (spec == null) height.snapTo(next) else height.animateTo(next, spec) { move.show(value) }
        move.show(height.value)
      } finally {
        move.end()
      }
    }
  }
}
