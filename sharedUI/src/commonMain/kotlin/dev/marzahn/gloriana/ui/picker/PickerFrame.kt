package dev.marzahn.gloriana.ui.picker

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.marzahn.gloriana.ui.components.ApplyDialogScrim
import dev.marzahn.gloriana.ui.components.DialogFocusHost
import dev.marzahn.gloriana.ui.components.Edge
import dev.marzahn.gloriana.ui.components.EdgeAlignment
import dev.marzahn.gloriana.ui.components.EdgeToEdgeDialogBars
import dev.marzahn.gloriana.ui.components.GlorianaIconButton
import dev.marzahn.gloriana.ui.components.Scrim
import dev.marzahn.gloriana.ui.components.SearchField
import dev.marzahn.gloriana.ui.components.SkeletonSurface
import dev.marzahn.gloriana.ui.components.dialogProperties
import dev.marzahn.gloriana.ui.navigation.ShellInsets
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.resources.ic_arrow_back_tight
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.picker_back
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.SheetStyle
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.lookShadow
import org.jetbrains.compose.resources.stringResource

private val PickerMaxWidth = 480.dp
private val PickerDialogMaxHeight = 620.dp
private val PickerHeaderMinHeight = 48.dp

class PickerFrame(val exit: PickerExit, val surface: SkeletonSurface)

@Composable
fun PickerDialog(
  onDismiss: () -> Unit,
  safeArea: WindowInsets = ShellInsets.safeArea,
  content: @Composable ColumnScope.(PickerFrame) -> Unit,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.panel
  val scrim = Scrim(colors.scrim, colors.scrimAlpha)
  val frame = when (GlorianaTheme.widthClass.sheetStyle) {
    SheetStyle.BottomSheet -> PickerFrame(PickerExit.Back, SkeletonSurface.Canvas)
    SheetStyle.Dialog -> PickerFrame(PickerExit.Close, SkeletonSurface.Raised)
  }
  val exit = frame.exit
  val properties = dialogProperties(scrim, dismissible = true, edgeToEdge = exit == PickerExit.Back)
  val container = when (exit) {
    PickerExit.Back -> Modifier
      .fillMaxSize()
      .background(colors.canvas)
      .windowInsetsPadding(safeArea)
      .imePadding()
    PickerExit.Close -> Modifier
      .padding(spacing.s24)
      .widthIn(max = PickerMaxWidth)
      .fillMaxWidth()
      .heightIn(max = PickerDialogMaxHeight)
      .fillMaxHeight()
      .lookShadow(GlorianaTheme.shadows.overlay, shape)
      .background(colors.raised, shape)
  }
  Dialog(onDismiss, properties) {
    if (exit == PickerExit.Back) EdgeToEdgeDialogBars() else ApplyDialogScrim(scrim)
    DialogFocusHost(onDismiss = onDismiss) { host ->
      Column(container.then(host)) { content(frame) }
    }
  }
}

@Composable
fun PickerHeader(
  title: String,
  exit: PickerExit,
  onExit: () -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  Row(
    modifier
      .fillMaxWidth()
      .heightIn(min = PickerHeaderMinHeight)
      .padding(start = if (exit == PickerExit.Back) 0.dp else spacing.s24, end = spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    if (exit == PickerExit.Back) {
      GlorianaIconButton(
        Res.drawable.ic_arrow_back_tight,
        stringResource(Res.string.picker_back),
        onExit,
        edge = EdgeAlignment(Edge.Start, GlorianaTheme.gutter),
      )
    }
    Column(Modifier.weight(1f)) {
      Text(title, style = type.titleLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (subtitle != null) Text(subtitle, style = type.bodyMedium, color = colors.textMuted, maxLines = 1)
    }
    if (exit == PickerExit.Close) {
      GlorianaIconButton(Res.drawable.ic_close, stringResource(Res.string.close), onExit)
    }
  }
}

@Composable
fun PickerSearchField(
  query: String,
  onQueryChange: (String) -> Unit,
  placeholder: String,
  modifier: Modifier = Modifier,
) {
  val focus = remember { FocusRequester() }
  val spacing = GlorianaTheme.spacing
  SearchField(
    query,
    onQueryChange,
    placeholder,
    modifier.fillMaxWidth().padding(horizontal = spacing.s16, vertical = spacing.s12).focusRequester(focus),
  )
  val focusOnOpen = GlorianaTheme.widthClass == WidthClass.Expanded
  LaunchedEffect(Unit) { if (focusOnOpen) focus.requestFocus() }
}
