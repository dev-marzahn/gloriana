package dev.marzahn.gloriana.ui.rendering.blocks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.navigation.noMotion
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_expand_more
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val ChevronSize = 18.dp
private val SummaryRowMinHeight = 40.dp
private val SummaryRowTouchHeight = 48.dp

@Composable
internal fun collapsibleBodyStyle(): TextStyle {
  val bodyMedium = GlorianaTheme.type.material.bodyMedium
  return GlorianaTheme.type.reading.copy(
    fontSize = bodyMedium.fontSize,
    lineHeight = bodyMedium.lineHeight,
  )
}

@Composable
fun CollapsibleBlock(
  open: Boolean,
  onToggle: () -> Unit,
  header: @Composable RowScope.() -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  val reduced = GlorianaTheme.reducedMotion
  val standard = GlorianaTheme.motion.standard
  val containerModifier = modifier
    .fillMaxWidth()
    .clip(shape)
    .background(colors.canvas, shape)
    .border(1.dp, colors.border, shape)
    .then(if (reduced) Modifier else Modifier.animateContentSize(standard.tween()))
  Column(containerModifier) {
    CollapsibleHeaderRow(open, onToggle, header)
    if (open) {
      HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
      content()
    }
  }
}

@Composable
private fun CollapsibleHeaderRow(
  open: Boolean,
  onToggle: () -> Unit,
  header: @Composable RowScope.() -> Unit,
) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.control
  val spacing = GlorianaTheme.spacing
  val reduced = GlorianaTheme.reducedMotion
  val standard = GlorianaTheme.motion.standard
  val minRowHeight = if (GlorianaTheme.widthClass.pointerDense) SummaryRowMinHeight else SummaryRowTouchHeight
  val stateText = stringResource(if (open) Res.string.details_expanded else Res.string.details_collapsed)
  Row(
    Modifier
      .fillMaxWidth()
      .defaultMinSize(minHeight = minRowHeight)
      .tappable(shape, onClick = onToggle)
      .semantics {
        role = Role.Button
        stateDescription = stateText
      }
      .padding(horizontal = spacing.s10, vertical = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s6),
  ) {
    AnimatedContent(
      targetState = open,
      transitionSpec = {
        if (reduced) noMotion() else fadeIn(standard.tween()) togetherWith fadeOut(standard.tween())
      },
    ) { expanded ->
      val icon = if (expanded) Res.drawable.ic_expand_more else Res.drawable.ic_chevron_right
      Icon(painterResource(icon), null, Modifier.size(ChevronSize), tint = colors.textMuted)
    }
    header()
  }
}
