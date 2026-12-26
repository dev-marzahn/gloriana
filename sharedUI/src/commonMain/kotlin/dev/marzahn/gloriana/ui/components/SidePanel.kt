package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import dev.marzahn.gloriana.ui.navigation.LocalScreenInsets
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.MotionSpring
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.lookShadow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val MODAL_WIDTH_SHARE = 0.88f
private val ModalMaxWidth = 360.dp
private val StandingWidth = 340.dp
private const val STANDING_INITIAL_SCALE = 0.92f
private val StandingPaneMinWidth = 700.dp

class ModalPanel(val open: Boolean, val swipeable: Boolean, val onOpenChange: (opens: Boolean) -> Unit)

@Composable
fun ModalSidePanel(
  modal: ModalPanel,
  panel: @Composable ColumnScope.() -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val appDirection = LocalLayoutDirection.current
  val colors = GlorianaTheme.colors
  val drawer = rememberPanelDrawer(modal.open, modal.onOpenChange)
  val outerMotionScheme = MaterialTheme.motionScheme
  val scrimFade = GlorianaTheme.motion.effects.default
  val drawerMotionScheme = remember(outerMotionScheme, scrimFade) { DrawerMotionScheme(outerMotionScheme, scrimFade) }
  BoxWithConstraints(modifier.watchesTouch(drawer)) {
    val sheetWidth = min(maxWidth * MODAL_WIDTH_SHARE, ModalMaxWidth)
    CompositionLocalProvider(LocalLayoutDirection provides appDirection.mirrored()) {
      MaterialTheme(motionScheme = drawerMotionScheme) {
        ModalNavigationDrawer(
          drawerContent = {
            ModalPanelSheet(drawer, sheetWidth) {
              AppLocals(appDirection, outerMotionScheme) {
                Column(Modifier.fillMaxSize().imePadding().takesInputOnceOpen(drawer), content = panel)
              }
            }
          },
          drawerState = drawer.state,
          gesturesEnabled = modal.swipeable,
          scrimColor = colors.scrim.copy(alpha = colors.scrimAlpha),
        ) {
          AppLocals(appDirection, outerMotionScheme, content)
        }
      }
    }
  }
}

@Composable
private fun AppLocals(direction: LayoutDirection, motionScheme: MotionScheme, content: @Composable () -> Unit) {
  MaterialTheme(motionScheme = motionScheme) {
    CompositionLocalProvider(LocalLayoutDirection provides direction, content = content)
  }
}

private class DrawerMotionScheme(
  private val base: MotionScheme,
  private val scrimFade: MotionSpring,
) : MotionScheme by base {
  override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = scrimFade.spec()
}

@Composable
private fun ModalPanelSheet(drawer: PanelDrawer, width: Dp, content: @Composable () -> Unit) {
  val colors = GlorianaTheme.colors
  val radius = GlorianaTheme.shapes.panelRadius
  val shape = RoundedCornerShape(topEnd = radius, bottomEnd = radius)
  val sheetVisible by remember(drawer) { derivedStateOf { drawer.showsPartOfSheet } }
  val shadow = if (sheetVisible) Modifier.lookShadow(GlorianaTheme.shadows.overlay, shape) else Modifier
  ModalDrawerSheet(
    drawerState = drawer.state,
    modifier = Modifier.onSizeChanged { drawer.sheetLaidOut(it.width) }.width(width).then(shadow),
    drawerShape = shape,
    drawerContainerColor = colors.raised,
    drawerContentColor = LocalContentColor.current,
    drawerTonalElevation = 0.dp,
    windowInsets = LocalScreenInsets.current,
  ) {
    if (sheetVisible) content()
  }
}

private class PanelDrawer(
  open: Boolean,
  private val inPlace: CoroutineDispatcher = Dispatchers.Unconfined,
  private val onOpeningHeld: () -> Unit,
) {
  val state = DrawerState(if (open) DrawerValue.Open else DrawerValue.Closed)
  var touched by mutableStateOf(false)
  var closesOnRelease by mutableStateOf(false)
    private set
  private var closedOffset by mutableFloatStateOf(Float.NaN)

  val shownWidth: Float
    get() = state.currentOffset - closedOffset

  val showsPartOfSheet: Boolean
    get() = shownWidth > 0f

  val restsOpen: Boolean?
    get() = state.isOpen.takeUnless { state.isAnimationRunning || isOffItsEdge }

  val isStoppedBetweenEdges: Boolean
    get() = !state.isAnimationRunning && isOffItsEdge

  val isStranded: Boolean
    get() = !touched && !closesOnRelease && isStoppedBetweenEdges

  private val isOffItsEdge: Boolean
    get() = !state.currentOffset.isNaN() && state.currentOffset != if (state.isOpen) 0f else closedOffset

  fun sheetLaidOut(widthPx: Int) {
    closedOffset = -widthPx.toFloat()
  }

  suspend fun slideTo(open: Boolean) = if (open) state.open() else state.close()

  suspend fun closeOnceReleased() {
    closesOnRelease = true
    try {
      snapshotFlow { touched }.first { !it }
      awaitSettlingAfterRelease()
      slideTo(open = false)
    } finally {
      closesOnRelease = false
    }
  }

  fun holdOpeningSlide(scope: CoroutineScope) {
    if (!state.isAnimationRunning || state.targetValue != DrawerValue.Open) return
    scope.interruptSlideInPlace()
    onOpeningHeld()
  }

  private fun CoroutineScope.interruptSlideInPlace() = launch(inPlace) { state.open() }.cancel()
}

@Composable
private fun Modifier.watchesTouch(drawer: PanelDrawer): Modifier {
  val direction = LocalLayoutDirection.current
  return pointerInput(drawer, direction) {
    try {
      coroutineScope {
        awaitPointerEventScope {
          while (true) {
            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
            drawer.touched = changes.any { it.pressed }
            val pressesSheet = changes.any {
              it.changedToDown() && it.position.distanceFromEnd(size.width, direction) < drawer.shownWidth
            }
            if (pressesSheet) drawer.holdOpeningSlide(this@coroutineScope)
          }
        }
      }
    } finally {
      drawer.touched = false
    }
  }
}

private fun Offset.distanceFromEnd(width: Int, direction: LayoutDirection): Float =
  if (direction == LayoutDirection.Ltr) width - x else x

@Composable
private fun Modifier.takesInputOnceOpen(drawer: PanelDrawer): Modifier {
  val entry = remember { FocusRequester() }
  val keyboard = LocalSoftwareKeyboardController.current
  val settledOpen by remember(drawer) { derivedStateOf { drawer.restsOpen == true } }
  return onceLaidOut(settledOpen) {
    if (settledOpen) {
      keyboard?.hide()
      entry.requestFocus()
    }
  }.focusRequester(entry).focusProperties { onExit = { cancelFocusChange() } }.focusGroup()
}

@Composable
private fun rememberPanelDrawer(open: Boolean, onOpenChange: (opens: Boolean) -> Unit): PanelDrawer {
  val wanted by rememberUpdatedState(open)
  val report by rememberUpdatedState(onOpenChange)
  val drawer = remember { PanelDrawer(open, onOpeningHeld = { if (!wanted) report(true) }) }
  LaunchedEffect(drawer) {
    snapshotFlow { drawer.restsOpen }
      .filterNotNull()
      .collect { restsOpen -> if (restsOpen != wanted && !drawer.closesOnRelease) report(restsOpen) }
  }
  LaunchedEffect(drawer, open) {
    when {
      !drawer.isStoppedBetweenEdges -> if (drawer.restsOpen != open) drawer.slideTo(open)
      !open -> drawer.closeOnceReleased()
    }
  }
  LaunchedEffect(drawer) {
    snapshotFlow { drawer.isStranded }
      .filter { it }
      .collect {
        awaitSettlingAfterRelease()
        if (drawer.isStranded) launch { drawer.slideTo(wanted) }
      }
  }
  return drawer
}

private suspend fun awaitSettlingAfterRelease() = withFrameNanos {}

private fun LayoutDirection.mirrored() = if (this == LayoutDirection.Ltr) LayoutDirection.Rtl else LayoutDirection.Ltr

@Composable
fun StandingSidePanel(open: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  val colors = GlorianaTheme.colors
  val motion = GlorianaTheme.motion
  AnimatedVisibility(
    open,
    modifier.fillMaxHeight(),
    enter = expandHorizontally(motion.spatial.default.spec(), Alignment.Start) +
      scaleIn(motion.spatial.default.spec(), initialScale = STANDING_INITIAL_SCALE) +
      fadeIn(motion.fade { default }),
    exit = shrinkHorizontally(motion.spatial.default.spec(), Alignment.Start) +
      scaleOut(motion.spatial.default.spec(), targetScale = STANDING_INITIAL_SCALE) +
      fadeOut(motion.fade { default }),
  ) {
    Row(Modifier.width(StandingWidth).fillMaxHeight().background(colors.pane)) {
      VerticalDivider(thickness = 1.dp, color = colors.borderSubtle)
      Column(Modifier.weight(1f).fillMaxHeight().imePadding(), content = content)
    }
  }
}

fun sidePanelStands(widthClass: WidthClass, paneWidth: Dp): Boolean =
  widthClass == WidthClass.Expanded && paneWidth >= StandingPaneMinWidth
