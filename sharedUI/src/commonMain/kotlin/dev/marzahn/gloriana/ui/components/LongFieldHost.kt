package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.flow.collectLatest

internal val CaretClearance = 8.dp
internal val BarLine = 1.dp
internal val DockedBarReach = 8.dp

@Stable
internal class DockedField(
  val caretIn: (LayoutCoordinates) -> Rect?,
  val bar: (@Composable () -> Unit)?,
)

@Stable
internal class LongFieldDock {
  var docked: DockedField? by mutableStateOf(null)
    private set

  fun dock(field: DockedField) {
    docked = field
  }

  fun undock(field: DockedField) {
    if (docked === field) docked = null
  }

  suspend fun keepCaretClear(distanceToClear: (DockedField) -> Float?, scrollBy: suspend (Float) -> Unit) {
    snapshotFlow { docked }.collectLatest { field ->
      if (field != null) {
        snapshotFlow { distanceToClear(field) }
          .collectLatest { distance -> if (distance != null && distance != 0f) scrollBy(distance) }
      }
    }
  }
}

internal val LocalLongFieldDock = staticCompositionLocalOf<LongFieldDock?> { null }

internal val LocalPageArea = staticCompositionLocalOf<PageArea?> { null }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LongFieldHost(
  scroll: ScrollState,
  clearance: BringIntoViewSpec,
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val latestClearance by rememberUpdatedState(clearance)
  val page = remember { PageArea { latestClearance } }
  val dock = remember { LongFieldDock() }
  val held = remember(dock, clearance) { HeldWhileDocked(dock, clearance) }
  val clearancePx = with(LocalDensity.current) { CaretClearance.toPx() }
  LaunchedEffect(dock, clearancePx, scroll) {
    dock.keepCaretClear(
      distanceToClear = { field -> page.distanceToClear(field, clearancePx) },
      scrollBy = { distance -> scroll.animateScrollBy(distance) },
    )
  }
  Column(modifier.imePadding()) {
    CompositionLocalProvider(
      LocalPageArea provides page,
      LocalLongFieldDock provides dock,
      LocalBringIntoViewSpec provides held,
    ) {
      Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().then(page.modifier), content = content)
    }
    DockedBar(dock.docked?.bar)
  }
}

@Composable
private fun DockedBar(bar: (@Composable () -> Unit)?) {
  val colors = GlorianaTheme.colors
  val reduced = GlorianaTheme.reducedMotion
  val spatial = GlorianaTheme.motion.spatial.default.spec<IntOffset>()
  AnimatedContent(
    targetState = bar,
    modifier = Modifier.fillMaxWidth().clip(ReachingAbove).claimFocusPress(LocalFocusPresses.current),
    transitionSpec = {
      val slide = if (reduced) {
        EnterTransition.None togetherWith ExitTransition.None
      } else {
        slideInVertically(spatial) { it } togetherWith slideOutVertically(spatial) { it }
      }
      slide using null
    },
    contentKey = { it != null },
  ) { shown ->
    if (shown != null) {
      Column(Modifier.fillMaxWidth().background(colors.canvas)) {
        Box(Modifier.fillMaxWidth().height(BarLine).background(colors.borderSubtle))
        shown()
      }
    }
  }
}

private object ReachingAbove : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val reach = with(density) { DockedBarReach.toPx() }
    return Outline.Rectangle(Rect(0f, -reach, size.width, size.height))
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Stable
internal class PageArea(private val clearance: () -> BringIntoViewSpec) {
  private var coordinates: LayoutCoordinates? = null
  var height by mutableIntStateOf(0)
    private set

  val modifier: Modifier = Modifier
    .onPlaced { coordinates = it }
    .onSizeChanged { height = it.height }

  fun holds(wantedHeight: Int): Boolean {
    val topWhenRestingOnTheBottom = (height - wantedHeight).toFloat()
    return clearance()
      .calculateScrollDistance(topWhenRestingOnTheBottom, wantedHeight.toFloat(), height.toFloat()) == 0f
  }

  fun distanceToClear(field: DockedField, margin: Float): Float? {
    val caret = coordinates?.takeIf { it.isAttached && height > 0 }?.let(field.caretIn)
    return caret?.let { clearance().calculateScrollDistance(it.top - margin, it.height + 2 * margin, height.toFloat()) }
  }
}

@OptIn(ExperimentalFoundationApi::class)
private class HeldWhileDocked(
  private val dock: LongFieldDock,
  private val clearance: BringIntoViewSpec,
) : BringIntoViewSpec {
  override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
    if (dock.docked != null) 0f else clearance.calculateScrollDistance(offset, size, containerSize)
}
