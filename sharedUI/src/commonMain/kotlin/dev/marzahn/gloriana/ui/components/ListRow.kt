package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.sharedContainerRow
import dev.marzahn.gloriana.ui.navigation.sharedName
import dev.marzahn.gloriana.ui.navigation.sharedPicture
import dev.marzahn.gloriana.ui.navigation.tileMorphShape
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_add
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.Spacing
import dev.marzahn.gloriana.ui.theme.animateLookColor
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

enum class ListDensity { Screen, Pane }

enum class RowSelection { NotSelectable, Unselected, Selected }

sealed interface RowLine {
  data class Plain(val text: String, val tone: LineTone? = null) : RowLine

  data class Styled(val text: AnnotatedString) : RowLine

  data class Explanation(val text: String, val tone: LineTone? = null) : RowLine

  data class Running(val text: String) : RowLine

  data class Flagged(val icon: DrawableResource, val text: String, val tone: LineTone) : RowLine

  class Formatted(val content: @Composable (TextStyle, Color) -> Unit) : RowLine
}

enum class LineTone { Muted, Subtle, Danger }

private val RowChevronSize = 20.dp

fun ListDensity.chevron(): (@Composable () -> Unit)? = when (this) {
  ListDensity.Screen -> {
    {
      Icon(
        painterResource(Res.drawable.ic_chevron_right),
        null,
        Modifier.size(RowChevronSize),
        tint = GlorianaTheme.colors.textMuted,
      )
    }
  }
  ListDensity.Pane -> null
}

private val FlagIconSize = 16.dp

internal val ListDensity.rowHeight: Dp
  get() = when (this) {
    ListDensity.Screen -> 72.dp
    ListDensity.Pane -> 56.dp
  }

private val ListDensity.addRowHeight: Dp
  get() = when (this) {
    ListDensity.Screen -> 48.dp
    ListDensity.Pane -> 40.dp
  }

private val DotSlot = 14.dp
private val Dot = 8.dp
private val DotHalo = 3.dp

private fun Modifier.rowClick(
  selection: RowSelection,
  shape: Shape,
  enabled: Boolean,
  onClick: (() -> Unit)?,
): Modifier {
  val indication = GlorianaIndication(shape)
  return if (onClick == null) {
    this
  } else if (selection == RowSelection.NotSelectable) {
    clickable(
      enabled = enabled,
      interactionSource = null,
      indication = indication,
      role = Role.Button,
      onClick = onClick,
    )
  } else {
    selectable(
      selected = selection == RowSelection.Selected,
      enabled = enabled,
      interactionSource = null,
      indication = indication,
      onClick = onClick,
    )
  }
}

@Composable
internal fun ListRow(
  name: String,
  line: RowLine?,
  onClick: (() -> Unit)?,
  avatar: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  selection: RowSelection = RowSelection.NotSelectable,
  density: ListDensity = ListDensity.Screen,
  time: String? = null,
  nameMark: (@Composable () -> Unit)? = null,
  thirdLine: RowLine? = null,
  trailing: (@Composable () -> Unit)? = null,
  enabled: Boolean = true,
  shared: SharedItem? = null,
  searchQuery: String = "",
) {
  val displayName = if (searchQuery.isNotBlank()) {
    highlightedMatch(name, searchQuery, GlorianaTheme.colors.accentText)
  } else {
    AnnotatedString(name)
  }
  ListRow(
    name = displayName,
    line = line,
    onClick = onClick,
    avatar = avatar,
    modifier = modifier,
    selection = selection,
    density = density,
    time = time,
    nameMark = nameMark,
    thirdLine = thirdLine,
    trailing = trailing,
    enabled = enabled,
    shared = shared,
  )
}

@Composable
internal fun ListRow(
  name: AnnotatedString,
  line: RowLine?,
  onClick: (() -> Unit)?,
  avatar: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  selection: RowSelection = RowSelection.NotSelectable,
  density: ListDensity = ListDensity.Screen,
  time: String? = null,
  nameMark: (@Composable () -> Unit)? = null,
  thirdLine: RowLine? = null,
  trailing: (@Composable () -> Unit)? = null,
  enabled: Boolean = true,
  shared: SharedItem? = null,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  val type = GlorianaTheme.type.material
  val selected = selection == RowSelection.Selected
  val containerFill = if (density == ListDensity.Screen) colors.canvas else Color.Transparent
  val fill by animateLookColor(if (selected) colors.accentSoft else colors.accentSoft.copy(alpha = 0f))
  val ring by animateLookColor(if (selected) colors.accentRing else colors.accentRing.copy(alpha = 0f))
  Box(
    modifier
      .fillMaxWidth()
      .sharedContainerRow(shared)
      .background(containerFill)
      .rowClick(selection, shape, enabled, onClick),
    contentAlignment = Alignment.TopStart,
  ) {
    Row(
      Modifier
        .fillMaxWidth()
        .wrapContentHeight(Alignment.Top)
        .background(fill, shape)
        .border(1.dp, ring, shape)
        .heightIn(min = density.rowHeight)
        .padding(horizontal = if (density == ListDensity.Screen) spacing.s8 else spacing.s10, vertical = spacing.s10),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
      Box(Modifier.sharedPicture(shared)) { avatar() }
      Column(Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s6)) {
          Text(
            name,
            Modifier.weight(1f, fill = false).sharedName(shared),
            style = type.titleMedium,
            color = colors.text.disabledUnless(enabled),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          nameMark?.invoke()
        }
        line?.let { RowLineText(it, type.bodyMedium, plainTone = LineTone.Muted, enabled = enabled) }
        thirdLine?.let { RowLineText(it, type.bodySmall, plainTone = LineTone.Subtle, enabled = enabled) }
      }
      if (time != null) Text(time, style = type.labelSmall, color = colors.textSubtle.disabledUnless(enabled))
      trailing?.invoke()
    }
  }
}

private val MarkHeight = 22.dp

@Composable
fun Mark(text: String, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val shape = GlorianaTheme.shapes.tag
  Box(
    modifier
      .heightIn(min = MarkHeight)
      .background(colors.surface2, shape)
      .border(1.dp, colors.borderSubtle, shape)
      .padding(horizontal = GlorianaTheme.spacing.s6),
    contentAlignment = Alignment.Center,
  ) {
    Text(text, style = GlorianaTheme.type.material.labelMedium, color = colors.textMuted, maxLines = 1)
  }
}

internal val ListDensity.tileSize: Dp
  get() = when (this) {
    ListDensity.Screen -> 40.dp
    ListDensity.Pane -> 36.dp
  }

private const val TILE_ICON_SHARE = 0.5f

@Composable
fun RowTile(icon: DrawableResource, density: ListDensity, modifier: Modifier = Modifier, enabled: Boolean = true) {
  val colors = GlorianaTheme.colors
  val side = density.tileSize
  Box(
    modifier.size(side).background(colors.surface2, tileMorphShape()),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painterResource(icon),
      null,
      Modifier.scaleWithContainer(side).size(side * TILE_ICON_SHARE),
      tint = colors.textMuted.disabledUnless(enabled),
    )
  }
}

@Composable
fun RunningDot(modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  Box(modifier.size(DotSlot), contentAlignment = Alignment.Center) {
    Box(Modifier.size(Dot + DotHalo * 2).background(colors.accentRing, GlorianaTheme.shapes.pill))
    Box(Modifier.size(Dot).background(colors.accent, GlorianaTheme.shapes.pill))
  }
}

@Composable
private fun LineTone.color(): Color {
  val colors = GlorianaTheme.colors
  return when (this) {
    LineTone.Muted -> colors.textMuted
    LineTone.Subtle -> colors.textSubtle
    LineTone.Danger -> colors.dangerText
  }
}

@Composable
private fun RowLineText(line: RowLine, style: TextStyle, plainTone: LineTone, enabled: Boolean) {
  val colors = GlorianaTheme.colors
  when (line) {
    is RowLine.Plain -> {
      val color = (line.tone ?: plainTone).color().disabledUnless(enabled)
      Text(line.text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    is RowLine.Styled -> Text(
      line.text,
      style = style,
      color = plainTone.color().disabledUnless(enabled),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    is RowLine.Explanation ->
      Text(line.text, style = style, color = (line.tone ?: plainTone).color().disabledUnless(enabled))
    is RowLine.Running -> Row(verticalAlignment = Alignment.CenterVertically) {
      RunningDot()
      Spacer(Modifier.width(GlorianaTheme.spacing.s6))
      Text(
        line.text,
        style = style,
        color = colors.accentText.disabledUnless(enabled),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    is RowLine.Flagged -> Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      val tint = line.tone.color().disabledUnless(enabled)
      Icon(painterResource(line.icon), null, Modifier.size(FlagIconSize), tint = tint)
      Text(line.text, style = style, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    is RowLine.Formatted -> line.content(style, plainTone.color())
  }
}

private val DashOn = 4.dp
private val DashOff = 3.dp
private val AddRowIconSize = 24.dp

private class AddRowMetrics(spacing: Spacing) {
  val padding = spacing.s12
  val gap = spacing.s10
  val horizontalChrome = padding * 2 + AddRowIconSize + gap
}

internal fun addRowWidth(labelWidth: Dp, spacing: Spacing): Dp = labelWidth + AddRowMetrics(spacing).horizontalChrome

@Composable
fun AddRow(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  density: ListDensity = ListDensity.Screen,
  enabled: Boolean = true,
  icon: DrawableResource = Res.drawable.ic_add,
) {
  val colors = GlorianaTheme.colors
  val metrics = AddRowMetrics(GlorianaTheme.spacing)
  val shape = GlorianaTheme.shapes.control
  val radius = GlorianaTheme.shapes.controlRadius
  val content = colors.textMuted.disabledUnless(enabled)
  Row(
    modifier
      .fillMaxWidth()
      .tappable(shape, enabled = enabled, onClick = onClick)
      .drawBehind {
        val stroke = 1.dp.toPx()
        drawRoundRect(
          color = colors.borderStrong.disabledUnless(enabled),
          topLeft = Offset(stroke / 2, stroke / 2),
          size = Size(size.width - stroke, size.height - stroke),
          cornerRadius = CornerRadius(radius.toPx()),
          style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(DashOn.toPx(), DashOff.toPx()))),
        )
      }
      .heightIn(min = density.addRowHeight)
      .padding(metrics.padding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(metrics.gap),
  ) {
    Icon(painterResource(icon), null, Modifier.size(AddRowIconSize), tint = content)
    Text(label, style = GlorianaTheme.type.material.labelLarge, color = content)
  }
}
