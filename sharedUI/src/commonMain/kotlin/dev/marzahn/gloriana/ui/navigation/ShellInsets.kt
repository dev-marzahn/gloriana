package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.background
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
import dev.marzahn.gloriana.ui.theme.GlorianaTheme

private val TopLevelSides = WindowInsetsSides.Top + WindowInsetsSides.Horizontal
private val SidesBesideRail = WindowInsetsSides.End + WindowInsetsSides.Vertical
private val RailSides = WindowInsetsSides.Start + WindowInsetsSides.Vertical
private val WorkbenchTopBarSides = WindowInsetsSides.Top + WindowInsetsSides.End

internal val LocalSafeArea = staticCompositionLocalOf<WindowInsets> {
  error("LocalSafeArea is provided by GlorianaApp")
}

internal object ShellInsets {
  val systemSafeArea: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

  val safeArea: WindowInsets
    @Composable get() = LocalSafeArea.current

  val topLevelScreen: WindowInsets
    @Composable get() = safeArea.only(TopLevelSides)

  val besideRail: WindowInsets
    @Composable get() = safeArea.only(SidesBesideRail)

  val rail: WindowInsets
    @Composable get() = safeArea.only(RailSides)

  val workbenchTopBar: WindowInsets
    @Composable get() = safeArea.only(WorkbenchTopBarSides)

  val workbenchListPane: WindowInsets
    @Composable get() = safeArea.only(WindowInsetsSides.Bottom)

  val workbenchDetailPaneEnd: WindowInsets
    @Composable get() = safeArea.only(WindowInsetsSides.End)

  val workbenchDetailPaneBottom: WindowInsets
    @Composable get() = safeArea.only(WindowInsetsSides.Bottom)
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
      Box(Modifier.fillMaxSize().background(GlorianaTheme.colors.canvas).then(padding)) { entry.Content() }
    }
  }
}
