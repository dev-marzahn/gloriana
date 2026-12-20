package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import dev.marzahn.gloriana.ui.rendering.web.live.LiveSections
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.details_summary
import org.jetbrains.compose.resources.stringResource

internal class SnapshotActions(
  val sections: LiveSections,
  val onLinkTap: (String) -> Unit,
  val goLive: (() -> Unit)?,
  private val variants: SnapshotVariants,
) {
  fun press(bitmap: SnapshotBitmap, offset: Offset) {
    if (bitmap.linkAt(offset.x, offset.y) != null) return
    val row = bitmap.summaryAt(offset) ?: return
    variants.prefetch(toggled(row.id, row.open))
  }

  fun tap(bitmap: SnapshotBitmap, offset: Offset) {
    val url = bitmap.linkAt(offset.x, offset.y)
    val row = bitmap.summaryAt(offset)
    when {
      url != null -> onLinkTap(url)
      row != null -> toggle(row.id, row.open)
      else -> goLive?.invoke()
    }
  }

  fun toggle(id: String, open: Boolean): Boolean {
    val towards = toggled(id, open)
    return sections.toggle(id, open).also { toggled -> if (toggled) variants.tapped(towards) }
  }

  private fun toggled(id: String, open: Boolean) = sections.choices + (id to !open)

  private fun SnapshotBitmap.summaryAt(offset: Offset) = summaries.firstOrNull { offset in it.bounds }
}

@Composable
internal fun SnapshotTile(bitmap: SnapshotBitmap, actions: SnapshotActions?, modifier: Modifier = Modifier) {
  Box(modifier) {
    Image(bitmap.image, null, Modifier.matchParentSize(), contentScale = ContentScale.FillWidth)
    if (actions != null) {
      val overlay = Modifier.matchParentSize().snapshotTap(bitmap, actions)
      if (bitmap.summaries.isEmpty()) Spacer(overlay) else SnapshotSummaryButtons(bitmap, actions, overlay)
    }
  }
}

@Composable
private fun SnapshotSummaryButtons(bitmap: SnapshotBitmap, actions: SnapshotActions, modifier: Modifier = Modifier) {
  val rows = remember(bitmap) {
    bitmap.summaries.groupBy { it.row }.values.map { parts -> parts.maxBy { it.bounds.width * it.bounds.height } }
  }
  val fallback = stringResource(Res.string.details_summary)
  val density = LocalDensity.current
  Box(modifier) {
    for (row in rows) {
      val label = actions.sections.label(row.id)?.ifBlank { fallback } ?: continue
      val state = stringResource(if (row.open) Res.string.details_expanded else Res.string.details_collapsed)
      val bounds = row.bounds
      Spacer(
        Modifier.absoluteOffset { IntOffset(bounds.left.toInt(), bounds.top.toInt()) }
          .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
          .semantics {
            role = Role.Button
            contentDescription = label
            stateDescription = state
            onClick { actions.toggle(row.id, row.open) }
          },
      )
    }
  }
}

internal fun Modifier.snapshotActivation(actions: SnapshotActions?): Modifier {
  val activate = actions?.goLive ?: return this
  return pointerHoverIcon(PointerIcon.Hand).semantics {
    onClick {
      activate()
      true
    }
  }
}

@Composable
private fun Modifier.snapshotTap(bitmap: SnapshotBitmap, actions: SnapshotActions): Modifier {
  if (actions.goLive == null && bitmap.links.isEmpty() && bitmap.summaries.isEmpty()) return this
  val latest by rememberUpdatedState(actions)
  val links = remember(bitmap) { bitmap.links.map { it.url }.distinct() }
  val base = if (links.isEmpty()) this else semantics {
    customActions = links.map { url ->
      CustomAccessibilityAction(label = url) {
        latest.onLinkTap(url)
        true
      }
    }
  }
  return base.pointerInput(bitmap) {
    val touchSlop = viewConfiguration.touchSlop
    val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false)
      latest.press(bitmap, down.position)
      var cancelled = false
      while (!cancelled) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id }
        if (change == null || change.isConsumed || (change.position - down.position).getDistance() > touchSlop) {
          cancelled = true
        } else if (change.changedToUpIgnoreConsumed()) {
          if (change.uptimeMillis - down.uptimeMillis < longPressTimeoutMs) {
            change.consume()
            latest.tap(bitmap, change.position)
          }
          cancelled = true
        }
      }
    }
  }
}
