package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.ic_expand_more_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Navigation
import dev.marzahn.gloriana.ui.theme.lookShadow
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

typealias PanelRow = @Composable () -> Unit

internal val PanelIconSize = 20.dp
private const val HALF_TURN = 180f

class PanelFold(
  val label: String,
  val detail: String,
  val unfolded: Boolean,
  val onToggle: () -> Unit,
)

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
    PanelFrame {
      FoldRow(fold.label, fold.detail, fold.unfolded, fold.onToggle)
      Unfolded(fold.unfolded) {
        Column { PanelRows(rows, dividerBeforeFirst = true) }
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
  val padding = panelRowPadding
  val policy = remember(padding) { PanelRowPolicy(padding) }
  rows.forEachIndexed { index, row ->
    if (dividerBeforeFirst || index > 0) RowDivider()
    Layout(row, Modifier.fillMaxWidth(), policy)
  }
}

private data class PanelRowPadding(val side: Dp, val edge: Dp)

private val panelRowPadding: PanelRowPadding
  @Composable @ReadOnlyComposable
  get() = PanelRowPadding(side = GlorianaTheme.spacing.s16, edge = GlorianaTheme.spacing.s14)

private data object PadsItself : ParentDataModifier {
  override fun Density.modifyParentData(parentData: Any?): Any = PadsItself
}

internal fun Modifier.padsItselfInPanel(): Modifier = then(PadsItself)

@Composable
@ReadOnlyComposable
internal fun Modifier.panelRowPadding(): Modifier =
  panelRowPadding.let { padding(horizontal = it.side, vertical = it.edge) }

private class PanelRowPolicy(private val padding: PanelRowPadding) : MeasurePolicy {
  override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
    val padsItself = measurables.any { it.parentData == PadsItself }
    val side = if (padsItself) 0 else padding.side.roundToPx()
    val edge = if (padsItself) 0 else padding.edge.roundToPx()
    val minWidth = if (padsItself) constraints.maxWidth else 0
    val room = constraints.copy(minWidth, minHeight = 0).offset(horizontal = -2 * side, vertical = -2 * edge)
    val placeables = measurables.map { it.measure(room) }
    val height = (placeables.maxOfOrNull { it.height } ?: 0) + 2 * edge
    return layout(constraints.maxWidth, height) { placeables.forEach { it.placeRelative(side, edge) } }
  }
}

@Composable
fun FoldRow(
  label: String,
  detail: String,
  unfolded: Boolean,
  onToggle: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val state = stringResource(if (unfolded) Res.string.details_expanded else Res.string.details_collapsed)
  val turn = animateFloatAsState(
    targetValue = if (unfolded) HALF_TURN else 0f,
    animationSpec = if (GlorianaTheme.reducedMotion) snap() else GlorianaTheme.motion.spatial.default.spec(),
    label = "fold-chevron",
  )
  Row(
    modifier
      .fillMaxWidth()
      .padding(spacing.s8)
      .heightIn(min = GlorianaTheme.widthClass.controlTarget)
      .tappable(GlorianaTheme.shapes.small, onClick = onToggle)
      .semantics { stateDescription = state }
      .padding(horizontal = spacing.s8, vertical = spacing.s4),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s16),
  ) {
    Column(Modifier.weight(1f)) {
      Text(label, style = GlorianaTheme.type.material.titleMedium, color = colors.text)
      Text(detail, style = GlorianaTheme.type.material.bodySmall, color = colors.textSubtle)
    }
    Icon(
      painterResource(Res.drawable.ic_expand_more_20),
      null,
      Modifier.size(ElizabethTokens.iconSmall).graphicsLayer { rotationZ = turn.value },
      tint = colors.textMuted,
    )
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
@ReadOnlyComposable
fun pushedPageTopPadding(showsBack: Boolean = GlorianaTheme.widthClass.navigation != Navigation.Workbench): Dp =
  if (showsBack) 0.dp else GlorianaTheme.spacing.s8

@Composable
@ReadOnlyComposable
fun pushedPagePadding(
  horizontal: Dp = GlorianaTheme.gutter,
  showsBack: Boolean = GlorianaTheme.widthClass.navigation != Navigation.Workbench,
): PaddingValues = PaddingValues(
  start = horizontal,
  top = pushedPageTopPadding(showsBack),
  end = horizontal,
  bottom = GlorianaTheme.gutter,
)
