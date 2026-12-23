package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemColors
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.AppMark
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
import dev.marzahn.gloriana.ui.components.TooltipSide
import dev.marzahn.gloriana.ui.theme.FocusRingExtent
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LookColors
import dev.marzahn.gloriana.ui.theme.focusRing
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

internal val RailWidth = 80.dp
private val RailEdge = 12.dp
private val MarkToFirstItem = 14.dp
private val RailItemGap = 6.dp

@Composable
@ReadOnlyComposable
private fun Modifier.railBesideSafeArea(): Modifier = windowInsetsPadding(ShellInsets.rail).width(RailWidth)

@Composable
private fun Modifier.destinationFocusRing(
  source: MutableInteractionSource,
  vertical: Dp = 0.dp,
): Modifier = padding(horizontal = FocusRingExtent, vertical = vertical).focusRing(source, GlorianaTheme.shapes.control)

@Composable
private fun LookColors.barItemColors(): NavigationBarItemColors = NavigationBarItemDefaults.colors(
  selectedIconColor = accentText,
  selectedTextColor = text,
  indicatorColor = accentSoft,
  unselectedIconColor = textMuted,
  unselectedTextColor = textMuted,
)

@Composable
private fun LookColors.railItemColors(): NavigationRailItemColors = NavigationRailItemDefaults.colors(
  selectedIconColor = accentText,
  selectedTextColor = text,
  indicatorColor = accentSoft,
  unselectedIconColor = textMuted,
  unselectedTextColor = textMuted,
)

@Composable
private fun DestinationIcon(destination: Destination, selected: Boolean, contentDescription: String?) {
  Icon(painterResource(if (selected) destination.selectedIcon else destination.icon), contentDescription)
}

@Composable
private fun DestinationLabel(destination: Destination) {
  Text(stringResource(destination.label), style = GlorianaTheme.type.material.labelMedium, maxLines = 1)
}

@Composable
internal fun GlorianaNavigationBar(
  current: Destination,
  onSelect: (Destination) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val itemColors = colors.barItemColors()
  Column(modifier) {
    HorizontalDivider(color = colors.border)
    NavigationBar(containerColor = colors.rail, tonalElevation = 0.dp) {
      Destination.entries.forEach { destination ->
        val selected = destination == current
        val source = remember { MutableInteractionSource() }
        NavigationBarItem(
          selected = selected,
          onClick = { onSelect(destination) },
          icon = { DestinationIcon(destination, selected, contentDescription = null) },
          modifier = Modifier.destinationFocusRing(source, vertical = FocusRingExtent),
          label = { DestinationLabel(destination) },
          colors = itemColors,
          interactionSource = source,
        )
      }
    }
  }
}

@Composable
internal fun NavigationBarSpace(modifier: Modifier = Modifier) {
  GlorianaNavigationBar(
    current = Destination.Home,
    onSelect = {},
    modifier = modifier.clearAndSetSemantics {}.layout { bar, constraints ->
      val measured = bar.measure(constraints)
      layout(measured.width, measured.height) {}
    },
  )
}

@Composable
internal fun LabelledNavigationRail(
  current: Destination,
  onSelect: (Destination) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val itemColors = colors.railItemColors()
  Row(modifier.fillMaxHeight().background(colors.rail)) {
    NavigationRail(
      modifier = Modifier.railBesideSafeArea(),
      containerColor = Color.Transparent,
      windowInsets = WindowInsets(0),
    ) {
      Destination.entries.forEach { destination ->
        val selected = destination == current
        val source = remember { MutableInteractionSource() }
        NavigationRailItem(
          selected = selected,
          onClick = { onSelect(destination) },
          icon = { DestinationIcon(destination, selected, contentDescription = null) },
          modifier = Modifier.destinationFocusRing(source),
          label = { DestinationLabel(destination) },
          colors = itemColors,
          interactionSource = source,
        )
      }
    }
    VerticalDivider(color = colors.border)
  }
}

@Composable
internal fun WorkbenchRail(current: Destination, onSelect: (Destination) -> Unit, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val itemColors = colors.railItemColors()
  val item = @Composable { destination: Destination ->
    IconOnlyRailItem(destination, destination == current, onSelect, itemColors)
  }
  Row(modifier.fillMaxHeight().background(colors.rail)) {
    Column(
      Modifier
        .fillMaxHeight()
        .railBesideSafeArea()
        .padding(vertical = RailEdge)
        .selectableGroup(),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      AppMark()
      Spacer(Modifier.height(MarkToFirstItem))
      Column(verticalArrangement = Arrangement.spacedBy(RailItemGap)) {
        Destination.entries.filter { it.railPlacement == RailPlacement.Top }.forEach { item(it) }
      }
      Spacer(Modifier.weight(1f))
      Column(verticalArrangement = Arrangement.spacedBy(RailItemGap)) {
        Destination.entries.filter { it.railPlacement == RailPlacement.Foot }.forEach { item(it) }
      }
    }
    VerticalDivider(color = colors.border)
  }
}

@Composable
private fun IconOnlyRailItem(
  destination: Destination,
  selected: Boolean,
  onSelect: (Destination) -> Unit,
  itemColors: NavigationRailItemColors,
  modifier: Modifier = Modifier,
) {
  val label = stringResource(destination.label)
  val source = remember { MutableInteractionSource() }
  GlorianaTooltip(label, modifier, TooltipSide.End) {
    NavigationRailItem(
      selected = selected,
      onClick = { onSelect(destination) },
      icon = { DestinationIcon(destination, selected, contentDescription = label) },
      modifier = Modifier.destinationFocusRing(source),
      colors = itemColors,
      interactionSource = source,
    )
  }
}
