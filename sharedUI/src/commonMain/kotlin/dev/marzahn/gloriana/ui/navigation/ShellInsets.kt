package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey

private val TopLevelSides = WindowInsetsSides.Top + WindowInsetsSides.Horizontal
private val SidesBesideRail = WindowInsetsSides.End + WindowInsetsSides.Vertical
private val RailSides = WindowInsetsSides.Start + WindowInsetsSides.Vertical
private val WorkbenchTopBarSides = WindowInsetsSides.Top + WindowInsetsSides.End
private val WorkbenchDetailSides = WindowInsetsSides.End + WindowInsetsSides.Bottom

internal object ShellInsets {
  val safeDrawingWithoutKeyboard: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

  val topLevelScreen: WindowInsets
    @Composable get() = safeDrawingWithoutKeyboard.only(TopLevelSides)

  val besideRail: WindowInsets
    @Composable get() = safeDrawingWithoutKeyboard.only(SidesBesideRail)

  val rail: WindowInsets
    @Composable get() = safeDrawingWithoutKeyboard.only(RailSides)

  val workbenchTopBar: WindowInsets
    @Composable get() = safeDrawingWithoutKeyboard.only(WorkbenchTopBarSides)

  val workbenchListPane: WindowInsets
    @Composable get() = safeDrawingWithoutKeyboard.only(WindowInsetsSides.Bottom)

  val workbenchDetailPane: WindowInsets
    @Composable get() = safeDrawingWithoutKeyboard.only(WorkbenchDetailSides)
}

interface DrawsBehindSystemBars : NavKey

val LocalScreenInsets = staticCompositionLocalOf { WindowInsets(0) }

internal data class ScreenInsets(val root: WindowInsets, val pushed: WindowInsets) {
  fun forDepth(depth: Int): WindowInsets = if (depth == 0) root else pushed

  fun around(stack: List<NavEntry<NavKey>>): List<NavEntry<NavKey>> =
    stack.mapIndexed { depth, entry -> entry.within(forDepth(depth)) }
}

private fun NavEntry<NavKey>.within(insets: WindowInsets): NavEntry<NavKey> {
  val entry = this
  return NavEntry(entry) { key: NavKey ->
    CompositionLocalProvider(LocalScreenInsets provides insets) {
      val padding = if (key is DrawsBehindSystemBars) Modifier else Modifier.windowInsetsPadding(insets)
      Box(Modifier.fillMaxSize().then(padding)) { entry.Content() }
    }
  }
}
