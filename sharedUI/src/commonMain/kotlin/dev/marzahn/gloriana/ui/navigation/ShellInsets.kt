package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
    @Composable @ReadOnlyComposable get() = LocalSafeArea.current

  val topLevelScreen: WindowInsets
    @Composable @ReadOnlyComposable get() = safeArea.only(TopLevelSides)

  val besideRail: WindowInsets
    @Composable @ReadOnlyComposable get() = safeArea.only(SidesBesideRail)

  val rail: WindowInsets
    @Composable @ReadOnlyComposable get() = safeArea.only(RailSides)

  val workbenchTopBar: WindowInsets
    @Composable @ReadOnlyComposable get() = safeArea.only(WorkbenchTopBarSides)

  val workbenchListPane: WindowInsets
    @Composable @ReadOnlyComposable get() = safeArea.only(WindowInsetsSides.Bottom)

  val workbenchDetailPaneEnd: WindowInsets
    @Composable @ReadOnlyComposable get() = safeArea.only(WindowInsetsSides.End)

  val workbenchDetailPaneBottom: WindowInsets
    @Composable @ReadOnlyComposable get() = safeArea.only(WindowInsetsSides.Bottom)
}

interface DrawsBehindSystemBars : NavKey

interface FullWidthDetailRoute : NavKey

private const val FULL_WIDTH_DETAIL_KEY = "dev.marzahn.gloriana.ui.navigation.FullWidthDetail"

internal val FullWidthDetailEntryMetadata: Map<String, Any> = mapOf(FULL_WIDTH_DETAIL_KEY to true)

internal fun NavEntry<*>.isFullWidthDetail(): Boolean = metadata[FULL_WIDTH_DETAIL_KEY] == true

internal val LocalDetailColumnInset = compositionLocalOf { 0.dp }

internal val LocalWindowHeight = compositionLocalOf { 0.dp }

internal val LocalSafeWindowHeightPx = compositionLocalOf { 0 }

val LocalScreenInsets = staticCompositionLocalOf { WindowInsets(0) }

internal data class KeyedEntry(val key: NavKey, val entry: NavEntry<NavKey>)

internal data class ScreenInsets(
  val root: WindowInsets,
  val pushed: WindowInsets,
  val rootReachesBehindBar: Boolean = false,
) {
  fun forDepth(depth: Int): WindowInsets = if (depth == 0) root else pushed

  fun wrap(item: KeyedEntry, depth: Int, containerTransitions: Boolean): NavEntry<NavKey> = item.entry.within(
    item.key,
    forDepth(depth),
    reachesBehindBar = rootReachesBehindBar && depth == 0,
    containerTransition = containerTransitions && item.key is SharedContainerRoute,
  )

  fun around(stack: List<KeyedEntry>, containerTransitions: Boolean): List<NavEntry<NavKey>> =
    stack.mapIndexed { depth, item -> wrap(item, depth, containerTransitions) }
}

private fun Modifier.windowHeightBehindBar(windowHeight: Dp): Modifier =
  wrapContentHeight(Alignment.Top, unbounded = true).height(windowHeight)

private fun NavEntry<NavKey>.within(
  key: NavKey,
  insets: WindowInsets,
  reachesBehindBar: Boolean,
  containerTransition: Boolean,
): NavEntry<NavKey> {
  val entry = this
  val content: @Composable (NavKey) -> Unit = { resolvedKey ->
    CompositionLocalProvider(LocalScreenInsets provides insets) {
      val padding = if (resolvedKey is DrawsBehindSystemBars) Modifier else Modifier.windowInsetsPadding(insets)
      val containerKey = (resolvedKey as? SharedContainerRoute)?.sharedContainerKey
      val height = if (reachesBehindBar) Modifier.windowHeightBehindBar(LocalWindowHeight.current) else Modifier
      Column(
        height
          .fillMaxSize()
          .sharedContainerPage(containerKey)
          .background(GlorianaTheme.colors.canvas)
          .clipToBounds(),
      ) {
        Box(
          Modifier
            .weight(1f)
            .fillMaxWidth()
            .sharedContainerPageContent(containerKey)
            .then(padding),
        ) {
          entry.Content()
        }
        if (reachesBehindBar) NavigationBarSpace()
      }
    }
  }
  val extraMetadata = buildMap {
    if (containerTransition) putAll(ContainerEntryMetadata)
    if (key is FullWidthDetailRoute) putAll(FullWidthDetailEntryMetadata)
  }
  return if (extraMetadata.isNotEmpty()) {
    NavEntry(
      key = key,
      contentKey = entry.contentKey,
      metadata = entry.metadata + extraMetadata,
      content = content,
    )
  } else {
    NavEntry(entry, content)
  }
}
