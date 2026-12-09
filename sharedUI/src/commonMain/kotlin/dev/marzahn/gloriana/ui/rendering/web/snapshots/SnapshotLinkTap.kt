package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics

@Composable
internal fun snapshotTapModifier(
  bitmap: SnapshotBitmap,
  isLive: Boolean,
  liveSupported: Boolean,
  onLinkTap: (String) -> Unit,
  onGoLive: () -> Unit,
): Modifier {
  val canTapLink = !isLive && bitmap.links.isNotEmpty()
  val canGoLive = liveSupported && !isLive
  if (!canTapLink && !canGoLive) return Modifier
  val hover = if (canGoLive) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier
  val distinctUrls = bitmap.links.mapTo(LinkedHashSet()) { it.url }.toList()
  return hover.snapshotTap(
    onTapAt = { offset ->
      val hitUrl = bitmap.linkAt(offset.x, offset.y)
      if (hitUrl != null) {
        onLinkTap(hitUrl)
      } else if (canGoLive) {
        onGoLive()
      }
    },
    onSemanticClick = if (canGoLive) onGoLive else null,
    linkUrls = distinctUrls,
    onLinkTap = onLinkTap,
  )
}

@Composable
private fun Modifier.snapshotTap(
  onTapAt: (Offset) -> Unit,
  onSemanticClick: (() -> Unit)?,
  linkUrls: List<String>,
  onLinkTap: (String) -> Unit,
): Modifier {
  val latestTapAt by rememberUpdatedState(onTapAt)
  val latestSemanticClick by rememberUpdatedState(onSemanticClick)
  val latestLinkTap by rememberUpdatedState(onLinkTap)
  val base = if (onSemanticClick != null || linkUrls.isNotEmpty()) {
    semantics {
      if (onSemanticClick != null) {
        onClick {
          latestSemanticClick?.invoke()
          true
        }
      }
      if (linkUrls.isNotEmpty()) {
        customActions = linkUrls.map { url ->
          CustomAccessibilityAction(label = url) {
            latestLinkTap(url)
            true
          }
        }
      }
    }
  } else {
    this
  }
  return base.pointerInput(Unit) {
    val touchSlop = viewConfiguration.touchSlop
    val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false)
      var cancelled = false
      while (!cancelled) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id }
        if (change == null || change.isConsumed || (change.position - down.position).getDistance() > touchSlop) {
          cancelled = true
        } else if (change.changedToUpIgnoreConsumed()) {
          if (change.uptimeMillis - down.uptimeMillis < longPressTimeoutMs) {
            change.consume()
            latestTapAt(change.position)
          }
          cancelled = true
        }
      }
    }
  }
}
