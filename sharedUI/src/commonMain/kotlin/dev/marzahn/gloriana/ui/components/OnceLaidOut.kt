package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

@Composable
internal fun Modifier.focusOnceLaidOut(wanted: Boolean = true): Modifier {
  val requester = remember { FocusRequester() }
  return focusRequester(requester).onceLaidOut(wanted) { if (wanted) requester.requestFocus() }
}

internal fun Modifier.onceLaidOut(vararg keys: Any?, action: () -> Unit): Modifier =
  this then OnceLaidOutElement(keys.asList(), action)

private data class OnceLaidOutElement(
  private val keys: List<Any?>,
  private val action: () -> Unit,
) : ModifierNodeElement<OnceLaidOutNode>() {
  override fun create() = OnceLaidOutNode(keys, action)

  override fun update(node: OnceLaidOutNode) = node.update(keys, action)

  override fun InspectorInfo.inspectableProperties() {
    name = "onceLaidOut"
    properties["keys"] = keys
  }
}

private class OnceLaidOutNode(
  private var keys: List<Any?>,
  private var action: () -> Unit,
) : Modifier.Node(), GlobalPositionAwareModifierNode {
  private var due = true

  fun update(keys: List<Any?>, action: () -> Unit) {
    if (keys != this.keys) due = true
    this.keys = keys
    this.action = action
  }

  override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
    if (!due) return
    due = false
    action()
  }

  override fun onReset() {
    due = true
  }
}
