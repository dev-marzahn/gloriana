package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.Dialog
import dev.marzahn.gloriana.ui.navigation.ShellInsets
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.lookShadow

private const val MODAL_WIDTH_SHARE = 0.88f
private val ModalMaxWidth = 360.dp
private val StandingWidth = 340.dp
private val StandingPaneMinWidth = 700.dp

@Composable
fun ModalSidePanel(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  val colors = GlorianaTheme.colors
  val radius = GlorianaTheme.shapes.panelRadius
  val shape = RoundedCornerShape(topStart = radius, bottomStart = radius)
  val scrim = Scrim(colors.scrim, colors.scrimAlpha)
  Dialog(onDismiss, dialogProperties(scrim, dismissible = true)) {
    ApplyDialogScrim(scrim)
    BoxWithConstraints(Modifier.fillMaxSize()) {
      val width = min(maxWidth * MODAL_WIDTH_SHARE, ModalMaxWidth)
      Row(Modifier.fillMaxSize()) {
        val outside = Modifier.clickable(interactionSource = null, indication = null, onClick = onDismiss)
        Box(Modifier.weight(1f).fillMaxHeight().then(outside))
        Column(
          Modifier
            .width(width)
            .fillMaxHeight()
            .lookShadow(GlorianaTheme.shadows.elevated, shape)
            .background(colors.raised, shape)
            .windowInsetsPadding(ShellInsets.safeDrawingWithoutKeyboard)
            .imePadding(),
          content = content,
        )
      }
    }
  }
}

@Composable
fun StandingSidePanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  val colors = GlorianaTheme.colors
  Row(modifier.width(StandingWidth).fillMaxHeight().background(colors.pane)) {
    VerticalDivider(thickness = 1.dp, color = colors.borderSubtle)
    Column(Modifier.weight(1f).fillMaxHeight().imePadding(), content = content)
  }
}

fun sidePanelStands(widthClass: WidthClass, paneWidth: Dp): Boolean =
  widthClass == WidthClass.Expanded && paneWidth >= StandingPaneMinWidth
