package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.Dialog
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.marzahn.gloriana.ui.navigation.ShellInsets
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.lookShadow

private const val MODAL_WIDTH_SHARE = 0.88f
private const val BACK_GESTURE_SHIFT = 0.25f
private val ModalMaxWidth = 360.dp
private val StandingWidth = 340.dp
private val StandingPaneMinWidth = 700.dp

class SidePanelLabels(val title: String, val close: String)

@Composable
fun ModalSidePanel(
  open: Boolean,
  labels: SidePanelLabels,
  onDismiss: () -> Unit,
  content: @Composable ColumnScope.() -> Unit,
) {
  val shown = remember { MutableTransitionState(false) }
  shown.targetState = open
  if (!shown.currentState && !shown.targetState) return
  val colors = GlorianaTheme.colors
  val motion = GlorianaTheme.motion
  val drawnByPanel = Scrim(colors.scrim, 0f)
  Dialog(onDismiss, dialogProperties(drawnByPanel, dismissible = true, edgeToEdge = true)) {
    ApplyDialogScrim(drawnByPanel)
    EdgeToEdgeDialogBars()
    val back = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(back, isBackEnabled = open, onBackCompleted = onDismiss)
    val backProgress = (back.transitionState as? NavigationEventTransitionState.InProgress)?.latestEvent?.progress ?: 0f
    val towardEnd = endEdgeSign()
    BoxWithConstraints(Modifier.fillMaxSize()) {
      val width = min(maxWidth * MODAL_WIDTH_SHARE, ModalMaxWidth)
      val swipe = rememberSwipeToClose(width, towardEnd, open, onDismiss)
      AnimatedVisibility(shown, enter = fadeIn(motion.standard.tween()), exit = fadeOut(motion.standard.tween())) {
        PanelScrim(labels.close, onDismiss, Modifier.graphicsLayer { alpha = 1f - swipe.closedFraction })
      }
      AnimatedVisibility(
        shown,
        Modifier
          .align(Alignment.CenterEnd)
          .then(swipe.draggable(enabled = open))
          .graphicsLayer {
            translationX = swipe.offset + towardEnd * backProgress * BACK_GESTURE_SHIFT * size.width
          },
        enter = slideInHorizontally(motion.enter.tween()) { (it * towardEnd).toInt() },
        exit = slideOutHorizontally(motion.exit.tween()) { (it * towardEnd).toInt() },
      ) {
        ModalPanelSurface(
          width,
          Modifier.semantics {
            paneTitle = labels.title
            dismiss {
              onDismiss()
              true
            }
          },
          content,
        )
      }
    }
  }
}

@Composable
private fun PanelScrim(label: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val dismiss by rememberUpdatedState(onDismiss)
  Box(
    modifier
      .fillMaxSize()
      .background(colors.scrim.copy(alpha = colors.scrimAlpha))
      .pointerInput(Unit) { detectTapGestures { dismiss() } }
      .semantics {
        contentDescription = label
        onClick {
          dismiss()
          true
        }
      },
  )
}

@Composable
private fun ModalPanelSurface(
  width: Dp,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val colors = GlorianaTheme.colors
  val radius = GlorianaTheme.shapes.panelRadius
  val shape = RoundedCornerShape(topStart = radius, bottomStart = radius)
  Column(
    modifier
      .width(width)
      .fillMaxHeight()
      .lookShadow(GlorianaTheme.shadows.elevated, shape)
      .background(colors.raised, shape)
      .windowInsetsPadding(ShellInsets.safeDrawingWithoutKeyboard)
      .imePadding(),
    content = content,
  )
}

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
