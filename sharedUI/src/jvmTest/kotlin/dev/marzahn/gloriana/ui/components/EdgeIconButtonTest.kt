package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_back_tight
import dev.marzahn.gloriana.ui.resources.ic_right_panel_close_tight
import dev.marzahn.gloriana.ui.resources.ic_right_panel_open_tight
import dev.marzahn.gloriana.ui.testing.assertOn
import dev.marzahn.gloriana.ui.testing.inkOf
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.DrawableResource
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class EdgeIconButtonTest {
  private val inset = 16.dp

  @Test
  fun `every edge icon draws its ink on its inset at either edge, on touch and pointer widths, in either direction`() {
    val icons = listOf(
      "Back" to Res.drawable.ic_arrow_back_tight,
      "PanelOpen" to Res.drawable.ic_right_panel_open_tight,
      "PanelClose" to Res.drawable.ic_right_panel_close_tight,
    )
    val cases = icons.flatMap { (name, icon) ->
      Edge.entries.flatMap { edge ->
        listOf(400.dp, 1000.dp).flatMap { width ->
          LayoutDirection.entries.flatMap { direction ->
            Control.entries.map { control -> Case(name, icon, edge, width, direction, control) }
          }
        }
      }
    }
    cases.forEach(::assertDrawnOnInset)
  }

  private enum class Control { Button, ToggleOff, ToggleOn }

  private class Case(
    val name: String,
    val icon: DrawableResource,
    val edge: Edge,
    val width: Dp,
    val direction: LayoutDirection,
    val control: Control,
  ) {
    val atLeft = (edge == Edge.Start) == (direction == LayoutDirection.Ltr)

    override fun toString() = "$name $control at $edge, $width wide, $direction"
  }

  private fun assertDrawnOnInset(case: Case) = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalLayoutDirection provides case.direction) {
        GlorianaTheme(WidthClass.of(case.width)) {
          Row(Modifier.width(case.width)) {
            if (case.edge == Edge.End) Spacer(Modifier.weight(1f))
            when (case.control) {
              Control.Button ->
                GlorianaIconButton(case.icon, "edge", {}, edge = EdgeAlignment(case.edge, inset))
              Control.ToggleOff ->
                GlorianaIconToggle(case.icon, "edge", false, {}, edge = EdgeAlignment(case.edge, inset))
              Control.ToggleOn ->
                GlorianaIconToggle(case.icon, "edge", true, {}, edge = EdgeAlignment(case.edge, inset))
            }
          }
        }
      }
    }
    val ink = inkOf("edge")
    if (case.atLeft) {
      assertOn(inset, ink.start, "$case: ink start")
    } else {
      assertOn(case.width - inset, ink.end, "$case: ink end")
    }
    val button = onNodeWithContentDescription("edge").getBoundsInRoot()
    assertTrue(button.left >= 0.dp && button.right <= case.width, "$case: button at ${button.left}..${button.right}")
  }
}
