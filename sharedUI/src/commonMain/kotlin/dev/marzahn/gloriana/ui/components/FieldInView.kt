package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusProperties
import androidx.compose.ui.focus.FocusProperties.Companion.UnsetFocusRect
import androidx.compose.ui.focus.FocusPropertiesModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.Focusability
import androidx.compose.ui.focus.getFocusedRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Composable
internal fun Modifier.keptInViewWhileTypedIn(): Modifier = this then KeptInViewElement(WindowInsets.ime)

internal fun Modifier.keepingItsSurroundingsInView(): Modifier = this then TypingFocusElement

private data class KeptInViewElement(private val keyboard: WindowInsets) : ModifierNodeElement<KeptInViewNode>() {
  override fun create() = KeptInViewNode(keyboard)

  override fun update(node: KeptInViewNode) {
    node.keyboard = keyboard
  }

  override fun InspectorInfo.inspectableProperties() {
    name = "keptInViewWhileTypedIn"
  }
}

private object KeptInViewKey

private class KeptInViewNode(var keyboard: WindowInsets) :
  DelegatingNode(),
  CompositionLocalConsumerModifierNode,
  LayoutAwareModifierNode,
  TraversableNode {
  override val traverseKey = KeptInViewKey
  private val focusedPart = delegate(FocusTargetModifierNode(Focusability.Never))
  private var height by mutableIntStateOf(0)

  override fun onRemeasured(size: IntSize) {
    height = size.height
  }

  fun keepInView(): Job = coroutineScope.launch {
    val page = currentValueOf(LocalPageArea)
    val density = requireDensity()
    snapshotFlow { Triple(keyboard.getBottom(density), page?.height, height) }.collectLatest { show(page) }
  }

  private suspend fun show(page: PageArea?) {
    when {
      page == null -> {
        bringIntoView()
        bringCaretIntoView()
      }
      page.holds(height) -> bringIntoView()
      else -> bringCaretIntoView()
    }
  }

  private suspend fun bringCaretIntoView() = bringIntoView { focusedPart.getFocusedRect() }
}

private data object TypingFocusElement : ModifierNodeElement<TypingFocusNode>() {
  override fun create() = TypingFocusNode()

  override fun update(node: TypingFocusNode) = Unit

  override fun InspectorInfo.inspectableProperties() {
    name = "keepingItsSurroundingsInView"
  }
}

private class TypingFocusNode :
  Modifier.Node(),
  FocusEventModifierNode,
  FocusPropertiesModifierNode,
  LayoutAwareModifierNode {
  private var keeping: Job? = null
  private var fieldSize = IntSize.Zero

  override fun onRemeasured(size: IntSize) {
    fieldSize = size
  }

  override fun applyFocusProperties(focusProperties: FocusProperties) {
    val caret = focusProperties.focusRect
    if (caret !== UnsetFocusRect) focusProperties.focusRect = caret.limitedTo(fieldSize)
  }

  override fun onFocusEvent(focusState: FocusState) {
    keeping?.cancel()
    keeping = if (focusState.isFocused) surroundings()?.keepInView() else null
  }

  override fun onDetach() {
    keeping?.cancel()
    keeping = null
  }

  private fun surroundings() = findNearestAncestor(KeptInViewKey) as? KeptInViewNode
}

private fun Rect.limitedTo(size: IntSize): Rect {
  val width = size.width.toFloat()
  val height = size.height.toFloat()
  return Rect(
    left = left.coerceIn(0f, width),
    top = top.coerceIn(0f, height),
    right = right.coerceIn(0f, width),
    bottom = bottom.coerceIn(0f, height),
  )
}
