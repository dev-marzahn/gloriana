package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.sharedContainerRow
import dev.marzahn.gloriana.ui.navigation.sharedName
import dev.marzahn.gloriana.ui.navigation.sharedPicture
import dev.marzahn.gloriana.ui.navigation.tileMorphShape
import dev.marzahn.gloriana.ui.theme.GlorianaIndication
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.withFullLineHeight
import dev.marzahn.gloriana.ui.theme.withTabularFigures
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

fun ListDensity.chevron(): (@Composable () -> Unit)? = when (this) {
  ListDensity.Screen -> {
    { RowChevron() }
  }
  ListDensity.Pane -> null
}

internal val ListDensity.rowHeight: Dp
  get() = when (this) {
    ListDensity.Screen -> ElizabethTokens.listRowTouch
    ListDensity.Pane -> ElizabethTokens.listRowDense
  }

internal val ListDensity.rowInset: Dp
  get() = when (this) {
    ListDensity.Screen -> ElizabethTokens.space8
    ListDensity.Pane -> ElizabethTokens.space10
  }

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
  liveChanges: Int = 0,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  val type = GlorianaTheme.type.material
  val containerFill = if (density == ListDensity.Screen) colors.canvas else Color.Transparent
  val look = rowLook(selection == RowSelection.Selected, liveChanges)
  CompositionLocalProvider(LocalContentColor provides look.name) {
    Box(
      modifier
        .aboveOthersWhileFocused()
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
          .fadeWhenDisabled(enabled)
          .background(look.fill, shape)
          .border(ElizabethTokens.hairline, look.edge, shape)
          .startMark(look.mark, GlorianaTheme.shapes.pill)
          .heightIn(min = density.rowHeight)
          .padding(horizontal = density.rowInset, vertical = spacing.s10),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
      ) {
        Box(Modifier.sharedPicture(shared)) { avatar() }
        Column(Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s6),
          ) {
            Text(
              name,
              Modifier.weight(1f, fill = false).sharedName(shared),
              style = type.titleMedium.withFullLineHeight(),
              color = look.name,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            nameMark?.invoke()
          }
          RowLineSlot(line, type.bodyMedium, plainTone = LineTone.Muted)
          RowLineSlot(thirdLine, type.bodySmall, plainTone = LineTone.Subtle, minHeight = ElizabethTokens.iconInline)
        }
        if (time != null) Text(time, style = type.labelSmall.withTabularFigures(), color = colors.textSubtle)
        trailing?.let { Box(Modifier.centeredWithoutGrowingRow().endingAtIcon()) { it() } }
      }
    }
  }
}

@Composable
internal fun Modifier.aboveOthersWhileFocused(): Modifier {
  var focused by remember { mutableStateOf(false) }
  return onFocusChanged { focused = it.hasFocus }.zIndex(if (focused) 1f else 0f)
}

@Composable
fun Mark(text: String, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  Text(
    text,
    modifier
      .background(colors.surface2, GlorianaTheme.shapes.tag)
      .padding(horizontal = GlorianaTheme.spacing.s8, vertical = ElizabethTokens.space2),
    style = GlorianaTheme.type.material.labelMedium.withFullLineHeight(),
    color = colors.textMuted,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}

internal val ListDensity.tileSize: Dp
  get() = when (this) {
    ListDensity.Screen -> 40.dp
    ListDensity.Pane -> 36.dp
  }

private const val TILE_ICON_SHARE = 0.5f

@Composable
fun RowTile(icon: DrawableResource, density: ListDensity, modifier: Modifier = Modifier) {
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
      tint = colors.textMuted,
    )
  }
}

@Composable
fun RunningDot(modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
  val colors = GlorianaTheme.colors
  val pill = GlorianaTheme.shapes.pill
  val halo = if (color.isSpecified) color.copy(alpha = color.alpha * colors.accentRing.alpha) else colors.accentSoft
  Box(
    modifier.size(ElizabethTokens.space14).background(halo, pill),
    contentAlignment = Alignment.Center,
  ) {
    Box(Modifier.size(ElizabethTokens.space8).background(color.takeOrElse { colors.accentText }, pill))
  }
}

@Composable
@ReadOnlyComposable
private fun LineTone.color(): Color {
  val colors = GlorianaTheme.colors
  return when (this) {
    LineTone.Muted -> colors.textMuted
    LineTone.Subtle -> colors.textSubtle
    LineTone.Danger -> colors.dangerText
  }
}

@Composable
private fun RowLineSlot(line: RowLine?, style: TextStyle, plainTone: LineTone, minHeight: Dp = 0.dp) =
  FadingRunningLine(line, { it is RowLine.Running }) { shown ->
    if (shown != null) {
      Box(Modifier.heightIn(min = minHeight), contentAlignment = Alignment.CenterStart) {
        RowLineText(shown, style.withFullLineHeight(), plainTone)
      }
    }
  }

@Composable
private fun RowLineText(line: RowLine, style: TextStyle, plainTone: LineTone) {
  when (line) {
    is RowLine.Plain -> {
      val color = (line.tone ?: plainTone).color()
      Text(line.text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    is RowLine.Styled ->
      Text(line.text, style = style, color = plainTone.color(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    is RowLine.Explanation -> Text(line.text, style = style, color = (line.tone ?: plainTone).color())
    is RowLine.Running -> RunningWords(line.text, style, maxLines = 1)
    is RowLine.Flagged -> Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      val tint = line.tone.color()
      Icon(painterResource(line.icon), null, Modifier.size(ElizabethTokens.iconInline), tint = tint)
      Text(line.text, style = style, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    is RowLine.Formatted -> line.content(style, plainTone.color())
  }
}
