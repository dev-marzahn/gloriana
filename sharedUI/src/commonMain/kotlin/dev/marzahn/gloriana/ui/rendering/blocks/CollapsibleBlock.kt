package dev.marzahn.gloriana.ui.rendering.blocks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.navigation.noMotion
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.details_collapsed
import dev.marzahn.gloriana.ui.resources.details_expanded
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.resources.ic_expand_more
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.focusRing
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val ChevronSize = 20.dp
private val SummaryRowMinHeight = 48.dp

@Composable
fun CollapsibleBlock(
  open: Boolean,
  onToggle: () -> Unit,
  summary: @Composable RowScope.() -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val shape = GlorianaTheme.shapes.control
  val spacing = GlorianaTheme.spacing
  val rowSource = remember { MutableInteractionSource() }
  Column(
    modifier
      .fillMaxWidth()
      .focusRing(rowSource, shape)
      .clip(shape)
      .background(GlorianaTheme.colors.surface2),
  ) {
    SummaryRow(open, onToggle, rowSource, summary)
    val body = @Composable {
      Column(Modifier.fillMaxWidth().padding(start = spacing.s12, end = spacing.s12, bottom = spacing.s12)) {
        content()
      }
    }
    if (GlorianaTheme.reducedMotion) {
      if (open) body()
    } else {
      AnimatedVisibility(open, enter = sectionEnter(), exit = sectionExit()) { body() }
    }
  }
}

@Composable
private fun sectionEnter(): EnterTransition {
  val motion = GlorianaTheme.motion
  return expandVertically(motion.spatial.default.spec(), expandFrom = Alignment.Top) + fadeIn(motion.fade { default })
}

@Composable
private fun sectionExit(): ExitTransition {
  val motion = GlorianaTheme.motion
  return shrinkVertically(motion.spatial.default.spec(), shrinkTowards = Alignment.Top) +
    fadeOut(motion.fade { default })
}

@Composable
private fun SummaryRow(
  open: Boolean,
  onToggle: () -> Unit,
  source: MutableInteractionSource,
  summary: @Composable RowScope.() -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val stateText = stringResource(if (open) Res.string.details_expanded else Res.string.details_collapsed)
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = SummaryRowMinHeight)
      .clickable(
        interactionSource = source,
        indication = GlorianaIndication(GlorianaTheme.shapes.control, GlorianaIndication.Feedback.RaisedFillOnly),
        role = Role.Button,
        onClick = onToggle,
      )
      .semantics { stateDescription = stateText }
      .padding(spacing.s12),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    Row(
      Modifier.weight(1f),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.s8),
      content = summary,
    )
    Chevron(open)
  }
}

@Composable
private fun Chevron(open: Boolean) {
  val reduced = GlorianaTheme.reducedMotion
  val motion = GlorianaTheme.motion
  AnimatedContent(
    targetState = open,
    transitionSpec = {
      if (reduced) noMotion() else fadeIn(motion.fade { default }) togetherWith fadeOut(motion.fade { default })
    },
  ) { expanded ->
    val icon = if (expanded) Res.drawable.ic_expand_more else Res.drawable.ic_chevron_right
    Icon(painterResource(icon), null, Modifier.size(ChevronSize), tint = GlorianaTheme.colors.textMuted)
  }
}
