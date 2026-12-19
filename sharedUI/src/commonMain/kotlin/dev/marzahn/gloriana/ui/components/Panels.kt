package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.ic_expand_less_20
import dev.marzahn.gloriana.ui.resources.ic_expand_more_20
import dev.marzahn.gloriana.ui.resources.ic_lock
import dev.marzahn.gloriana.ui.resources.panel_model
import dev.marzahn.gloriana.ui.resources.panel_model_heading
import dev.marzahn.gloriana.ui.resources.panel_private
import dev.marzahn.gloriana.ui.resources.panel_private_heading
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import dev.marzahn.gloriana.ui.theme.lookShadow
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

typealias PanelRow = @Composable () -> Unit

private val PanelIconSize = 20.dp
private val AudienceIconSize = 14.dp
private val FoldRowMinHeight = 48.dp

class PanelFold(
  val label: String,
  val detail: String,
  val unfolded: Boolean,
  val onToggle: () -> Unit,
)

enum class PanelAudience(val tag: StringResource, val spokenHeading: StringResource, val icon: DrawableResource?) {
  Model(Res.string.panel_model, Res.string.panel_model_heading, icon = null),
  Private(Res.string.panel_private, Res.string.panel_private_heading, Res.drawable.ic_lock),
}

@Composable
fun Panel(
  icon: DrawableResource,
  title: String,
  rows: List<PanelRow>,
  modifier: Modifier = Modifier,
  intro: String? = null,
  audience: PanelAudience? = null,
) {
  PanelSection(icon, title, modifier, intro, audience) {
    PanelFrame {
      PanelRows(rows)
    }
  }
}

@Composable
fun FoldablePanel(
  icon: DrawableResource,
  title: String,
  fold: PanelFold,
  rows: List<PanelRow>,
  modifier: Modifier = Modifier,
  intro: String? = null,
) {
  PanelSection(icon, title, modifier, intro) {
    PanelFrame(Modifier.animateContentSize(GlorianaTheme.motion.standard.tween())) {
      val radius = GlorianaTheme.shapes.panelRadius
      val shape = if (fold.unfolded) {
        RoundedCornerShape(topStart = radius, topEnd = radius)
      } else {
        GlorianaTheme.shapes.panel
      }
      FoldRow(fold.label, fold.detail, fold.unfolded, fold.onToggle, shape = shape)
      if (fold.unfolded) {
        PanelRows(rows, dividerBeforeFirst = true)
      }
    }
  }
}

@Composable
private fun PanelSection(
  icon: DrawableResource,
  title: String,
  modifier: Modifier = Modifier,
  intro: String? = null,
  audience: PanelAudience? = null,
  content: @Composable () -> Unit,
) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    PanelHeading(icon, title, audience = audience)
    if (intro != null) {
      Text(intro, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
    }
    content()
  }
}

@Composable
private fun PanelRows(rows: List<PanelRow>, dividerBeforeFirst: Boolean = false) {
  val spacing = GlorianaTheme.spacing
  rows.forEachIndexed { index, row ->
    if (dividerBeforeFirst || index > 0) RowDivider()
    Box(Modifier.fillMaxWidth().padding(horizontal = spacing.s16, vertical = spacing.s14)) { row() }
  }
}

@Composable
fun FoldRow(
  label: String,
  detail: String,
  unfolded: Boolean,
  onToggle: () -> Unit,
  modifier: Modifier = Modifier,
  shape: Shape = GlorianaTheme.shapes.panel,
) {
  val colors = GlorianaTheme.colors
  val state = stringResource(if (unfolded) Res.string.details_expanded else Res.string.details_collapsed)
  Row(
    modifier
      .fillMaxWidth()
      .heightIn(min = FoldRowMinHeight)
      .tappable(shape, onClick = onToggle)
      .semantics { stateDescription = state }
      .padding(horizontal = GlorianaTheme.spacing.s16, vertical = GlorianaTheme.spacing.s12),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12),
  ) {
    Icon(
      painterResource(if (unfolded) Res.drawable.ic_expand_less_20 else Res.drawable.ic_expand_more_20),
      null,
      Modifier.size(PanelIconSize),
      tint = colors.textSubtle,
    )
    Column {
      Text(label, style = GlorianaTheme.type.material.titleMedium, color = colors.text)
      Text(detail, style = GlorianaTheme.type.material.bodySmall, color = colors.textSubtle)
    }
  }
}

@Composable
fun PanelHeading(
  icon: DrawableResource,
  title: String,
  modifier: Modifier = Modifier,
  audience: PanelAudience? = null,
) {
  val colors = GlorianaTheme.colors
  val spoken = audience?.let { stringResource(it.spokenHeading, title) }
  Row(
    modifier.semantics(mergeDescendants = true) {
      heading()
      spoken?.let { contentDescription = it }
    },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    Icon(painterResource(icon), null, Modifier.size(PanelIconSize), tint = colors.textSubtle)
    Text(
      title,
      Modifier.weight(1f).alignByBaseline(),
      style = GlorianaTheme.type.material.titleLarge,
      color = colors.text,
    )
    audience?.let { AudienceTag(it, Modifier.alignByBaseline()) }
  }
}

@Composable
private fun AudienceTag(audience: PanelAudience, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  Row(modifier, Arrangement.spacedBy(GlorianaTheme.spacing.s4), Alignment.CenterVertically) {
    audience.icon?.let { Icon(painterResource(it), null, Modifier.size(AudienceIconSize), tint = colors.textSubtle) }
    Text(stringResource(audience.tag), style = GlorianaTheme.type.material.bodySmall, color = colors.textSubtle)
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
