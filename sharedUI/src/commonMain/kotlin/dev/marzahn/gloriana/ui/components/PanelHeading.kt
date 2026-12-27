package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_lock
import dev.marzahn.gloriana.ui.resources.panel_model
import dev.marzahn.gloriana.ui.resources.panel_model_heading
import dev.marzahn.gloriana.ui.resources.panel_private
import dev.marzahn.gloriana.ui.resources.panel_private_heading
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private val AudienceIconSize = 14.dp

enum class PanelAudience(val tag: StringResource, val spokenHeading: StringResource, val icon: DrawableResource?) {
  Model(Res.string.panel_model, Res.string.panel_model_heading, icon = null),
  Private(Res.string.panel_private, Res.string.panel_private_heading, Res.drawable.ic_lock),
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
  val spacing = GlorianaTheme.spacing
  val titleStyle = GlorianaTheme.type.material.titleLarge
  val capHeightShare = GlorianaTheme.fonts.displayCapHeightShare
  val policy = remember(spacing, titleStyle.fontSize, capHeightShare) {
    PanelHeadingPolicy(
      gap = spacing.s8,
      tagUnderTitleGap = spacing.s4,
      titleFontSize = titleStyle.fontSize,
      capHeightShare = capHeightShare,
    )
  }
  Layout(
    content = {
      Icon(painterResource(icon), null, Modifier.size(PanelIconSize), tint = colors.textSubtle)
      Text(title, style = titleStyle, color = colors.text)
      audience?.let { AudienceTag(it) }
    },
    modifier = modifier.semantics(mergeDescendants = true) {
      heading()
      spoken?.let { contentDescription = it }
    },
    measurePolicy = policy,
  )
}

private class PanelHeadingPolicy(
  private val gap: Dp,
  private val tagUnderTitleGap: Dp,
  private val titleFontSize: TextUnit,
  private val capHeightShare: Float,
) : MeasurePolicy {
  override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
    val (icon, title) = measurables
    val tag = measurables.getOrNull(2)
    val free = constraints.copy(minWidth = 0, minHeight = 0)
    val iconPlaced = icon.measure(free)
    val titleStart = iconPlaced.width + gap.roundToPx()
    val textWidth = (constraints.maxWidth - titleStart).coerceAtLeast(0)
    val texts = when {
      tag == null -> titleAlone(title.measure(free.copy(maxWidth = textWidth)))
      fitsOnOneLine(title, tag, textWidth) -> titleBesideTag(title, tag, free, textWidth)
      else -> titleAboveTag(title, tag, free.copy(maxWidth = textWidth))
    }
    val capHeight = titleFontSize.toPx() * capHeightShare
    val capsCentre = texts.titleTop + texts.title[FirstBaseline] - capHeight / 2
    val iconTop = (capsCentre - iconPlaced.height / 2f).roundToInt().coerceAtLeast(0)
    return layout(constraints.maxWidth, maxOf(texts.height, iconTop + iconPlaced.height)) {
      iconPlaced.placeRelative(0, iconTop)
      texts.title.placeRelative(titleStart, texts.titleTop)
      texts.tag?.let { it.placeable.placeRelative(titleStart + it.offset.x, it.offset.y) }
    }
  }

  private fun titleAlone(title: Placeable) = HeadingTexts(title, titleTop = 0, tag = null, height = title.height)

  private fun MeasureScope.fitsOnOneLine(title: Measurable, tag: Measurable, textWidth: Int): Boolean {
    val oneLine = title.maxIntrinsicWidth(Constraints.Infinity) + tag.maxIntrinsicWidth(Constraints.Infinity)
    return oneLine + gap.roundToPx() <= textWidth
  }

  private fun MeasureScope.titleBesideTag(
    title: Measurable,
    tag: Measurable,
    free: Constraints,
    textWidth: Int,
  ): HeadingTexts {
    val tagPlaced = tag.measure(free)
    val titleWidth = textWidth - gap.roundToPx() - tagPlaced.width
    val titlePlaced = title.measure(Constraints.fixedWidth(titleWidth))
    val titleBaseline = titlePlaced[FirstBaseline]
    val tagBaseline = tagPlaced[FirstBaseline]
    val baseline = maxOf(titleBaseline, tagBaseline)
    return HeadingTexts(
      title = titlePlaced,
      titleTop = baseline - titleBaseline,
      tag = PlacedTag(tagPlaced, IntOffset(textWidth - tagPlaced.width, baseline - tagBaseline)),
      height = baseline + maxOf(titlePlaced.height - titleBaseline, tagPlaced.height - tagBaseline),
    )
  }

  private fun MeasureScope.titleAboveTag(
    title: Measurable,
    tag: Measurable,
    textConstraints: Constraints,
  ): HeadingTexts {
    val titlePlaced = title.measure(textConstraints)
    val tagPlaced = tag.measure(textConstraints)
    val tagTop = titlePlaced.height + tagUnderTitleGap.roundToPx()
    return HeadingTexts(
      title = titlePlaced,
      titleTop = 0,
      tag = PlacedTag(tagPlaced, IntOffset(0, tagTop)),
      height = tagTop + tagPlaced.height,
    )
  }
}

private class HeadingTexts(
  val title: Placeable,
  val titleTop: Int,
  val tag: PlacedTag?,
  val height: Int,
)

private class PlacedTag(val placeable: Placeable, val offset: IntOffset)

@Composable
private fun AudienceTag(audience: PanelAudience, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  Row(modifier, Arrangement.spacedBy(GlorianaTheme.spacing.s4), Alignment.CenterVertically) {
    audience.icon?.let { Icon(painterResource(it), null, Modifier.size(AudienceIconSize), tint = colors.textSubtle) }
    Text(stringResource(audience.tag), style = GlorianaTheme.type.material.bodySmall, color = colors.textSubtle)
  }
}
