package dev.marzahn.gloriana.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.EmptyState
import dev.marzahn.gloriana.ui.lists.KeyHintFooter
import dev.marzahn.gloriana.ui.lists.KeyHints
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private val TopRowHeight = 48.dp
private val ListPaneWidth = 330.dp
internal val DetailMaxWidth = 700.dp

const val WORKBENCH_DETAIL_PANE_TAG = "workbench-detail-pane"
const val PINNED_HEADER_SEPARATOR_TAG = "pinned-header-separator"

sealed interface TopLevelContent {
  val idle: EmptyBlock
  val create: TitleCreate?
  val onNewFolder: (() -> Unit)? get() = null
  val reorder: ReorderControl?

  data class Empty(override val idle: EmptyBlock) : TopLevelContent {
    override val create: TitleCreate? get() = null
    override val reorder: ReorderControl? get() = null
  }

  class Items(
    override val idle: EmptyBlock,
    override val create: TitleCreate? = null,
    override val onNewFolder: (() -> Unit)? = null,
    override val reorder: ReorderControl? = null,
    val keyHints: KeyHints? = null,
    val scroll: ScrollableState,
    val list: @Composable () -> Unit,
  ) : TopLevelContent
}

@Composable
fun TopLevelScreen(
  destination: Destination,
  content: TopLevelContent,
  modifier: Modifier = Modifier,
  kindPicker: (@Composable (edgePadding: Dp) -> Unit)? = null,
) {
  val activeReorder = content.reorder?.takeIf { it.active }
  val panes = LocalWorkbenchPanes.current
  if (panes != null) {
    Workbench(destination, content, activeReorder, panes, modifier, kindPicker)
  } else {
    Column(modifier.fillMaxSize()) {
      val gutter = GlorianaTheme.gutter
      PinnedTopHeader(content, activeReorder, Modifier.background(GlorianaTheme.colors.canvas)) {
        TitleRow(destination, content, gutter)
        Spacer(Modifier.height(GlorianaTheme.spacing.s8))
        kindPicker?.let { KindPickerRow(gutter, it) }
        if (activeReorder != null) ReorderHint(withKeys = false, gutter, destination.gapBelowReorderHint)
      }
      when (content) {
        is TopLevelContent.Empty -> EmptyState(content.idle, Modifier.weight(1f).fillMaxWidth().padding(gutter))
        is TopLevelContent.Items -> Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) { content.list() }
      }
    }
  }
}

@Composable
private fun PinnedTopHeader(
  content: TopLevelContent,
  activeReorder: ReorderControl?,
  modifier: Modifier = Modifier,
  body: @Composable ColumnScope.() -> Unit,
) {
  Box(modifier.fillMaxWidth()) {
    if (activeReorder != null) {
      PinnedReorderHeader(activeReorder.scroll, content = body)
    } else {
      Column(Modifier.fillMaxWidth(), content = body)
    }
    if (content is TopLevelContent.Items) {
      PinnedHeaderSeparator(content.scroll, Modifier.align(Alignment.BottomCenter))
    }
  }
}

@Composable
private fun KindPickerRow(edgePadding: Dp, kindPicker: @Composable (edgePadding: Dp) -> Unit) {
  Box(Modifier.fillMaxWidth().padding(bottom = GlorianaTheme.spacing.s12)) {
    kindPicker(edgePadding)
  }
}

private val Destination.gapBelowReorderHint: Dp
  @Composable @ReadOnlyComposable get() = when (this) {
    Destination.Library -> GlorianaTheme.spacing.s12
    Destination.Chats, Destination.Settings -> GlorianaTheme.spacing.s8
  }

@Composable
private fun Workbench(
  destination: Destination,
  content: TopLevelContent,
  activeReorder: ReorderControl?,
  panes: WorkbenchPanes,
  modifier: Modifier = Modifier,
  kindPicker: (@Composable (edgePadding: Dp) -> Unit)? = null,
) {
  val colors = GlorianaTheme.colors
  val listPaneEdgePadding = GlorianaTheme.spacing.s12
  Column(modifier.fillMaxSize()) {
    TopBar(destination, content)
    Row(Modifier.weight(1f).fillMaxWidth()) {
      val listPane = Modifier.width(ListPaneWidth).fillMaxHeight().background(colors.pane)
      Column(listPane.windowInsetsPadding(ShellInsets.workbenchListPane)) {
        if (activeReorder != null || kindPicker != null) {
          PinnedTopHeader(content, activeReorder) {
            kindPicker?.let {
              Spacer(Modifier.height(listPaneEdgePadding))
              KindPickerRow(listPaneEdgePadding, it)
            }
            if (activeReorder != null) {
              ReorderHint(withKeys = true, GlorianaTheme.spacing.s16, destination.gapBelowReorderHint)
            }
          }
        }
        if (content is TopLevelContent.Items) {
          Box(Modifier.weight(1f).clipToBounds()) { content.list() }
          content.keyHints?.takeIf { it.work(somethingOpen = panes.detail != null) }?.let { KeyHintFooter(it) }
        }
      }
      VerticalDivider(color = colors.border)
      DetailPane(panes.detailStack, content.idle, Modifier.weight(1f).fillMaxHeight())
    }
  }
}

@Composable
private fun DetailPane(detailStack: List<NavEntry<NavKey>>, idle: EmptyBlock, modifier: Modifier = Modifier) {
  val transitions = rememberDetailPaneTransitions()
  val density = LocalDensity.current
  var paneWidth by remember { mutableStateOf(0.dp) }
  val fullWidthColumnInset = ((paneWidth - DetailMaxWidth) / 2).coerceAtLeast(0.dp)
  Box(modifier.clipToBounds().testTag(WORKBENCH_DETAIL_PANE_TAG)) {
    Box(
      Modifier
        .fillMaxSize()
        .windowInsetsPadding(ShellInsets.workbenchDetailPaneEnd)
        .onSizeChanged { paneWidth = with(density) { it.width.toDp() } },
      contentAlignment = Alignment.TopCenter,
    ) {
      AnimatedContent(
        targetState = detailStack,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = { transitions.between(initialState, targetState) },
        contentAlignment = Alignment.TopCenter,
        contentKey = { it.lastOrNull()?.contentKey },
      ) { stack ->
        val shown = stack.lastOrNull()
        val fullWidth = shown != null && shown.isFullWidthDetail()
        val columnInset = if (fullWidth) fullWidthColumnInset else 0.dp
        CompositionLocalProvider(LocalDetailColumnInset provides columnInset) {
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val contentModifier = if (fullWidth) {
              Modifier.fillMaxSize()
            } else {
              Modifier.widthIn(max = DetailMaxWidth).fillMaxSize()
            }
            Box(contentModifier) {
              if (shown != null) {
                shown.Content()
              } else {
                val aboveBottomBar = Modifier
                  .fillMaxSize()
                  .background(GlorianaTheme.colors.canvas)
                  .windowInsetsPadding(ShellInsets.workbenchDetailPaneBottom)
                EmptyState(idle, aboveBottomBar.padding(GlorianaTheme.gutter))
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TopBar(destination: Destination, content: TopLevelContent) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Column(Modifier.fillMaxWidth().background(colors.canvas).windowInsetsPadding(ShellInsets.workbenchTopBar)) {
    Row(
      Modifier.fillMaxWidth().heightIn(min = TopRowHeight).padding(start = GlorianaTheme.gutter, end = spacing.s12),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        stringResource(destination.label),
        Modifier.weight(1f),
        style = GlorianaTheme.type.material.titleLarge,
        color = colors.text,
      )
      TitleActions(content.create, content.reorder, ButtonSize.Small, content.onNewFolder)
    }
    HorizontalDivider(color = colors.border)
  }
}

@Composable
internal fun PinnedHeaderSeparator(scroll: ScrollableState, modifier: Modifier = Modifier) {
  val scrolled by remember(scroll) { derivedStateOf { scroll.canScrollBackward } }
  val alpha by animateFloatAsState(
    targetValue = if (scrolled) 1f else 0f,
    animationSpec = GlorianaTheme.motion.fade { fast },
  )
  if (alpha > 0f) {
    HorizontalDivider(
      modifier = modifier.testTag(PINNED_HEADER_SEPARATOR_TAG),
      thickness = 1.dp,
      color = GlorianaTheme.colors.borderSubtle.copy(alpha = alpha),
    )
  }
}

@Composable
private fun TitleRow(destination: Destination, content: TopLevelContent, inset: Dp) {
  val endsWithIcon = content.create == null && content.reorder?.active != true &&
    (content.onNewFolder != null || content.reorder != null)
  val endInset = if (endsWithIcon) GlorianaTheme.spacing.s12 else inset
  Row(
    Modifier.fillMaxWidth().heightIn(min = TopRowHeight).padding(start = inset, end = endInset),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      stringResource(destination.label),
      Modifier.weight(1f),
      style = GlorianaTheme.type.material.headlineLarge,
      color = GlorianaTheme.colors.text,
    )
    TitleActions(content.create, content.reorder, ButtonSize.Regular, content.onNewFolder)
  }
}
