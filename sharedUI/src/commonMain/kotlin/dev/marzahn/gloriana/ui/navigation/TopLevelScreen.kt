package dev.marzahn.gloriana.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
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

private val TitleRowHeight = 64.dp
private val TopBarHeight = 48.dp
private val ListPaneWidth = 330.dp
internal val DetailMaxWidth = 700.dp

const val WORKBENCH_DETAIL_PANE_TAG = "workbench-detail-pane"

sealed interface TopLevelContent {
  val idle: EmptyBlock
  val onCreate: (() -> Unit)?
  val reorder: ReorderControl?

  data class Empty(override val idle: EmptyBlock) : TopLevelContent {
    override val onCreate: (() -> Unit)? get() = null
    override val reorder: ReorderControl? get() = null
  }

  class Items(
    override val idle: EmptyBlock,
    val listInset: Dp,
    override val onCreate: (() -> Unit)? = null,
    override val reorder: ReorderControl? = null,
    val keyHints: KeyHints? = null,
    val list: @Composable (header: @Composable () -> Unit) -> Unit,
  ) : TopLevelContent
}

private val TopLevelContent.reordering: Boolean get() = reorder?.active == true

@Composable
fun TopLevelScreen(
  destination: Destination,
  content: TopLevelContent,
  modifier: Modifier = Modifier,
  kindPicker: (@Composable () -> Unit)? = null,
) {
  val panes = LocalWorkbenchPanes.current
  if (panes != null) {
    Workbench(destination, content, panes, modifier, kindPicker)
  } else {
    when (content) {
      is TopLevelContent.Empty -> Column(modifier.fillMaxSize()) {
        val gutter = GlorianaTheme.gutter
        TitleRow(destination, content, gutter)
        kindPicker?.let { KindPickerRow(it, gutter) }
        EmptyState(content.idle, Modifier.weight(1f).fillMaxWidth().padding(gutter))
      }
      is TopLevelContent.Items -> Column(modifier.fillMaxSize()) {
        val gutter = GlorianaTheme.gutter
        val activeReorder = content.reorder?.takeIf { it.active }
        if (activeReorder != null) {
          PinnedReorderHeader(activeReorder.scroll) {
            TitleRow(destination, content, gutter)
            kindPicker?.let { KindPickerRow(it, gutter) }
            ReorderHint(withKeys = false, gutter)
          }
        }
        val inset = gutter - content.listInset
        Box(Modifier.weight(1f).fillMaxWidth()) {
          content.list {
            if (activeReorder == null) {
              Column {
                TitleRow(destination, content, inset)
                kindPicker?.let { KindPickerRow(it, inset) }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun KindPickerRow(kindPicker: @Composable () -> Unit, inset: Dp) {
  Box(Modifier.fillMaxWidth().padding(start = inset, end = inset, bottom = GlorianaTheme.spacing.s8)) { kindPicker() }
}

@Composable
private fun Workbench(
  destination: Destination,
  content: TopLevelContent,
  panes: WorkbenchPanes,
  modifier: Modifier = Modifier,
  kindPicker: (@Composable () -> Unit)? = null,
) {
  val colors = GlorianaTheme.colors
  Column(modifier.fillMaxSize()) {
    TopBar(destination, content)
    Row(Modifier.weight(1f).fillMaxWidth()) {
      val listPane = Modifier.width(ListPaneWidth).fillMaxHeight().background(colors.pane)
      Column(listPane.windowInsetsPadding(ShellInsets.workbenchListPane)) {
        val activeReorder = content.reorder?.takeIf { it.active }
        if (activeReorder != null) {
          PinnedReorderHeader(activeReorder.scroll) {
            kindPicker?.let { Box(Modifier.fillMaxWidth().padding(GlorianaTheme.spacing.s8)) { it() } }
            ReorderHint(withKeys = true, GlorianaTheme.spacing.s16)
          }
        } else {
          kindPicker?.let { Box(Modifier.fillMaxWidth().padding(GlorianaTheme.spacing.s8)) { it() } }
        }
        if (content is TopLevelContent.Items) {
          Box(Modifier.weight(1f)) { content.list {} }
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
  AnimatedContent(
    targetState = detailStack,
    modifier = modifier.clipToBounds().testTag(WORKBENCH_DETAIL_PANE_TAG),
    transitionSpec = { transitions.between(initialState, targetState) },
    contentAlignment = Alignment.TopCenter,
    contentKey = { it.lastOrNull()?.contentKey },
  ) { stack ->
    val shown = stack.lastOrNull()
    val besideEndCutout = Modifier.fillMaxSize().windowInsetsPadding(ShellInsets.workbenchDetailPaneEnd)
    Box(besideEndCutout, contentAlignment = Alignment.TopCenter) {
      Box(Modifier.widthIn(max = DetailMaxWidth).fillMaxSize()) {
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

@Composable
private fun TopBar(destination: Destination, content: TopLevelContent) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  Column(Modifier.fillMaxWidth().background(colors.canvas).windowInsetsPadding(ShellInsets.workbenchTopBar)) {
    Row(
      Modifier.fillMaxWidth().heightIn(min = TopBarHeight).padding(start = GlorianaTheme.gutter, end = spacing.s12),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        stringResource(destination.label),
        Modifier.weight(1f),
        style = GlorianaTheme.type.material.titleLarge,
        color = colors.text,
      )
      TitleActions(content.onCreate, content.reorder, ButtonSize.Small)
    }
    HorizontalDivider(color = colors.border)
  }
}

@Composable
private fun TitleRow(destination: Destination, content: TopLevelContent, inset: Dp) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = TitleRowHeight).padding(horizontal = inset),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      stringResource(destination.label),
      Modifier.weight(1f),
      style = GlorianaTheme.type.material.headlineLarge,
      color = GlorianaTheme.colors.text,
    )
    TitleActions(content.onCreate, content.reorder, ButtonSize.Regular)
  }
}
