package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.GlorianaGroupedMenu
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.IconButtonRow
import dev.marzahn.gloriana.ui.components.MenuGroup
import dev.marzahn.gloriana.ui.components.MenuItem
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_more_horiz_20
import dev.marzahn.gloriana.ui.resources.message_more
import org.jetbrains.compose.resources.stringResource

private val UserMoreGap = 6.dp

internal sealed interface MenuPlace {
  data class At(val point: IntOffset) : MenuPlace

  data object More : MenuPlace
}

internal class RowMenu(val groups: List<MenuGroup>, val at: MenuPlace?, val moveTo: (MenuPlace?) -> Unit) {
  val items: List<MenuItem> get() = groups.flatMap { it.items }
  val moreOpen: Boolean get() = at == MenuPlace.More
}

internal fun showsMoreOnReach(reached: Boolean): Boolean = keyboardAndPointerFirst && reached

@Composable
internal fun BubbleWithMenu(menu: RowMenu, end: UserEnd, bubble: @Composable () -> Unit) {
  Box {
    bubble()
    val at = menu.at as? MenuPlace.At
    Box(Modifier.offset { at?.point ?: IntOffset.Zero }.size(0.dp)) {
      GlorianaGroupedMenu(at != null && menu.items.isNotEmpty(), { menu.moveTo(null) }, menu.groups)
    }
    if (end.moreUnderBubble) {
      Box(Modifier.align(Alignment.BottomEnd).hangBelow(UserMoreGap)) { MoreButton(menu) }
    }
  }
}

@Composable
internal fun ReplyFooter(moves: SwipeMoves?, menu: RowMenu, showMore: Boolean) {
  if (moves == null && !showMore) return
  IconButtonRow(minHeight = ButtonSize.XS.minHeight) {
    if (moves != null) SwipeControlItems(moves)
    if (showMore) MoreButton(menu)
  }
}

@Composable
internal fun MoreButton(menu: RowMenu) {
  Box {
    GlorianaIconButton(
      Res.drawable.ic_more_horiz_20,
      stringResource(Res.string.message_more),
      { menu.moveTo(MenuPlace.More) },
      size = ButtonSize.XS.minHeight,
    )
    GlorianaGroupedMenu(menu.moreOpen, { menu.moveTo(null) }, menu.groups)
  }
}

private fun Modifier.hangBelow(gap: Dp): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints)
  layout(placeable.width, 0) { placeable.place(0, gap.roundToPx()) }
}
