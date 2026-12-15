package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import dev.marzahn.gloriana.ui.navigation.LocalScreenInsets
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.lookShadow
import kotlinx.coroutines.flow.filterNotNull

private const val MODAL_WIDTH_SHARE = 0.88f
private val ModalMaxWidth = 360.dp
private val StandingWidth = 340.dp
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
  BoxWithConstraints(modifier) {
    val sheetWidth = min(maxWidth * MODAL_WIDTH_SHARE, ModalMaxWidth)
    CompositionLocalProvider(LocalLayoutDirection provides appDirection.mirrored()) {
      ModalNavigationDrawer(
        drawerContent = {
          ModalPanelSheet(drawer, sheetWidth) {
            CompositionLocalProvider(LocalLayoutDirection provides appDirection) {
              Column(Modifier.fillMaxSize().imePadding().takesInputOnceOpen(drawer), content = panel)
            }
          }
        },
        drawerState = drawer,
        gesturesEnabled = modal.swipeable,
        scrimColor = colors.scrim.copy(alpha = colors.scrimAlpha),
      ) {
        CompositionLocalProvider(LocalLayoutDirection provides appDirection, content = content)
      }
    }
  }
}

@Composable
private fun ModalPanelSheet(drawer: DrawerState, width: Dp, content: @Composable () -> Unit) {
  val colors = GlorianaTheme.colors
  val radius = GlorianaTheme.shapes.panelRadius
  val shape = RoundedCornerShape(topEnd = radius, bottomEnd = radius)
  var laidOutWidthPx by remember { mutableStateOf<Int?>(null) }
  val sheetVisible by remember(drawer) { derivedStateOf { drawer.showsPartOfSheet(laidOutWidthPx) } }
  val screenInsets = LocalScreenInsets.current
  val topInset = screenInsets.only(WindowInsetsSides.Top)
  val contentInsets = screenInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
  val shadow = if (sheetVisible) Modifier.lookShadow(GlorianaTheme.shadows.elevated, shape) else Modifier
  ModalDrawerSheet(
    drawerState = drawer,
    modifier = Modifier
      .windowInsetsPadding(topInset)
      .onSizeChanged { laidOutWidthPx = it.width }
      .width(width)
      .then(shadow),
    drawerShape = shape,
    drawerContainerColor = colors.raised,
    drawerContentColor = LocalContentColor.current,
    drawerTonalElevation = 0.dp,
    windowInsets = contentInsets,
  ) {
    if (sheetVisible) content()
  }
}

private fun DrawerState.showsPartOfSheet(laidOutWidthPx: Int?): Boolean {
  val offset = currentOffset
  if (offset.isNaN() || laidOutWidthPx == null) return false
  return offset > -laidOutWidthPx
}

@Composable
private fun Modifier.takesInputOnceOpen(drawer: DrawerState): Modifier {
  val entry = remember { FocusRequester() }
  val keyboard = LocalSoftwareKeyboardController.current
  val settledOpen by remember(drawer) { derivedStateOf { drawer.settledValue() == DrawerValue.Open } }
  LaunchedEffect(settledOpen) {
    if (!settledOpen) return@LaunchedEffect
    keyboard?.hide()
    entry.requestFocus()
  }
  return focusRequester(entry).focusProperties { onExit = { cancelFocusChange() } }.focusGroup()
}

@Composable
private fun rememberPanelDrawer(open: Boolean, onOpenChange: (opens: Boolean) -> Unit): DrawerState {
  val drawer = remember { DrawerState(open.toDrawerValue()) }
  val wanted by rememberUpdatedState(open)
  val report by rememberUpdatedState(onOpenChange)
  LaunchedEffect(drawer) {
    snapshotFlow { drawer.settledValue() }
      .filterNotNull()
      .collect { settled -> if (settled != wanted.toDrawerValue()) report(settled == DrawerValue.Open) }
  }
  LaunchedEffect(drawer, open) {
    if (drawer.settledValue() == open.toDrawerValue()) return@LaunchedEffect
    if (open) drawer.open() else drawer.close()
  }
  return drawer
}

private fun DrawerState.settledValue(): DrawerValue? =
  currentValue.takeIf { !isAnimationRunning && it == targetValue }

private fun Boolean.toDrawerValue() = if (this) DrawerValue.Open else DrawerValue.Closed

private fun LayoutDirection.mirrored() = if (this == LayoutDirection.Ltr) LayoutDirection.Rtl else LayoutDirection.Ltr

@Composable
fun StandingSidePanel(open: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  val colors = GlorianaTheme.colors
  val motion = GlorianaTheme.motion
  val towardEnd = endEdgeSign()
  AnimatedVisibility(
    open,
    modifier.fillMaxHeight(),
    enter = expandHorizontally(motion.enter.tween(), Alignment.Start) +
      slideInHorizontally(motion.enter.tween()) { (it * towardEnd).toInt() },
    exit = shrinkHorizontally(motion.exit.tween(), Alignment.Start) +
      slideOutHorizontally(motion.exit.tween()) { (it * towardEnd).toInt() },
  ) {
    Row(Modifier.width(StandingWidth).fillMaxHeight().background(colors.pane)) {
      VerticalDivider(thickness = 1.dp, color = colors.borderSubtle)
      Column(Modifier.weight(1f).fillMaxHeight().imePadding(), content = content)
    }
  }
}

@Composable
private fun endEdgeSign(): Float = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f

fun sidePanelStands(widthClass: WidthClass, paneWidth: Dp): Boolean =
  widthClass == WidthClass.Expanded && paneWidth >= StandingPaneMinWidth
