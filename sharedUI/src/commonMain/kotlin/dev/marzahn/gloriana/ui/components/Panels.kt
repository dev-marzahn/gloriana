package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import dev.marzahn.gloriana.ui.theme.lookShadow
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

typealias PanelRow = @Composable () -> Unit

private val PanelIconSize = 20.dp

@Composable
fun Panel(
  icon: DrawableResource,
  title: String,
  rows: List<PanelRow>,
  modifier: Modifier = Modifier,
  intro: String? = null,
) {
  val spacing = GlorianaTheme.spacing
  Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
    PanelHeading(icon, title)
    if (intro != null) {
      Text(intro, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
    }
    PanelFrame {
      rows.forEachIndexed { index, row ->
        if (index > 0) RowDivider()
        Box(Modifier.fillMaxWidth().padding(horizontal = spacing.s16, vertical = spacing.s14)) { row() }
      }
    }
  }
}

@Composable
fun PanelHeading(icon: DrawableResource, title: String, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  Row(
    modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    Icon(painterResource(icon), null, Modifier.size(PanelIconSize), tint = colors.textSubtle)
    Text(title, style = GlorianaTheme.type.material.titleLarge, color = colors.text)
  }
}

@Composable
fun PanelFrame(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.panel
  Column(
    modifier
      .fillMaxWidth()
      .lookShadow(GlorianaTheme.shadows.soft, shape)
      .background(colors.raised, shape)
      .border(1.dp, colors.border, shape),
    content = content,
  )
}

@Composable
fun RowDivider(modifier: Modifier = Modifier) {
  HorizontalDivider(modifier, thickness = 1.dp, color = GlorianaTheme.colors.borderSubtle)
}

@Composable
fun BackButton(label: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
  val gutter = GlorianaTheme.gutter
  Row(modifier.offset(x = -gutter), verticalAlignment = Alignment.CenterVertically) {
    EdgeIconButton(EdgeIcon.Back, label, onBack, Edge.Start, gutter)
    Text(
      label,
      Modifier
        .semantics { hideFromAccessibility() }
        .pointerInput(onBack) { detectTapGestures { onBack() } }
        .padding(end = GlorianaTheme.spacing.s8),
      style = GlorianaTheme.type.material.labelLarge,
      color = GlorianaTheme.colors.textMuted,
    )
  }
}

@Composable
fun pushedPageTopPadding(showsBack: Boolean = GlorianaTheme.widthClass.navigation != Navigation.Workbench): Dp =
  if (showsBack) 0.dp else GlorianaTheme.spacing.s8

@Composable
fun pushedPagePadding(
  horizontal: Dp = GlorianaTheme.gutter,
  showsBack: Boolean = GlorianaTheme.widthClass.navigation != Navigation.Workbench,
): PaddingValues = PaddingValues(
  start = horizontal,
  top = pushedPageTopPadding(showsBack),
  end = horizontal,
  bottom = GlorianaTheme.gutter,
)
