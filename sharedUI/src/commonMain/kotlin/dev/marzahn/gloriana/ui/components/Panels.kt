package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_back_tight
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.interactionState
import dev.marzahn.gloriana.ui.theme.lookShadow
import dev.marzahn.gloriana.ui.theme.pick
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

typealias PanelRow = @Composable () -> Unit

private val PanelIconSize = 20.dp
private val BackButtonFillMinHeight = 40.dp
private val BackButtonTargetVerticalPadding = 4.dp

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
  val spacing = GlorianaTheme.spacing
  val gutter = GlorianaTheme.gutter
  val colors = GlorianaTheme.colors
  val interactionSource = remember { MutableInteractionSource() }
  val contentColor by animateLookColor(
    interactionSource.interactionState().pick(colors.textMuted, colors.text),
  )
  val fillStartInset = gutter - spacing.s8
  Box(
    modifier
      .pullStartBy(gutter)
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        role = Role.Button,
        onClick = onBack,
      )
      .padding(start = fillStartInset, top = BackButtonTargetVerticalPadding, bottom = BackButtonTargetVerticalPadding),
  ) {
    Row(
      Modifier
        .heightIn(min = BackButtonFillMinHeight)
        .indication(interactionSource, GlorianaIndication(GlorianaTheme.shapes.control))
        .padding(start = spacing.s8, end = spacing.s12, top = spacing.s10, bottom = spacing.s10),
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(painterResource(Res.drawable.ic_arrow_back_tight), contentDescription = null, tint = contentColor)
      Text(
        label,
        style = GlorianaTheme.type.material.labelLarge,
        color = contentColor,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

private fun Modifier.pullStartBy(pull: Dp): Modifier = layout { measurable, constraints ->
  val pullPx = pull.roundToPx()
  val widened = constraints.copy(
    minWidth = 0,
    maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + pullPx else Constraints.Infinity,
  )
  val placeable = measurable.measure(widened)
  layout((placeable.width - pullPx).coerceAtLeast(0), placeable.height) {
    placeable.placeRelative(-pullPx, 0)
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
