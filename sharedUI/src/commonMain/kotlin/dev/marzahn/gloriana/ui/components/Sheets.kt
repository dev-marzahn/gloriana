package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.SheetStyle
import dev.marzahn.gloriana.ui.theme.lookShadow
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private val DialogMaxWidth = 480.dp
private val DragHandleHeight = 48.dp

private enum class DialogKind { Plain, Alert }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Modifier.fitVisibleSheetHeight(
  sheetState: SheetState,
  dismissible: Boolean,
  viewportHeight: Int,
  partialOffset: Float,
): Modifier {
  val density = LocalDensity.current
  val bottomInset = BottomSheetDefaults.modalWindowInsets.getBottom(density)
  val dragHandleHeight = if (dismissible) with(density) { DragHandleHeight.roundToPx() } else 0
  return this.layout { measurable, constraints ->
    if (!sheetState.hasPartiallyExpandedState || viewportHeight <= 0) {
      val placeable = measurable.measure(constraints)
      return@layout layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }
    val naturalHeight = measurable.maxIntrinsicHeight(constraints.maxWidth)
      .coerceIn(constraints.minHeight, constraints.maxHeight)
    val effectiveOffset = sheetState.requireOffset().coerceAtMost(partialOffset)
    val visibleBottom = viewportHeight - bottomInset
    val visibleMaxHeight = (visibleBottom - effectiveOffset - dragHandleHeight)
      .roundToInt()
      .coerceIn(constraints.minHeight, naturalHeight)
    val placeable = measurable.measure(constraints.copy(maxHeight = visibleMaxHeight))
    layout(placeable.width, naturalHeight) { placeable.placeRelative(0, 0) }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberPartialOffset(sheetState: SheetState, viewportHeight: Int): Float {
  var partialOffset by remember(sheetState, viewportHeight, sheetState.hasPartiallyExpandedState) {
    mutableStateOf(viewportHeight / 2f)
  }
  var settledPartial by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(sheetState, sheetState.hasPartiallyExpandedState) {
    if (sheetState.hasPartiallyExpandedState && !settledPartial) {
      settledPartial = true
      if (sheetState.targetValue == SheetValue.Expanded) {
        sheetState.partialExpand()
      }
    }
  }
  LaunchedEffect(sheetState, viewportHeight, sheetState.currentValue, sheetState.isAnimationRunning) {
    val atRestPartial = sheetState.hasPartiallyExpandedState &&
      sheetState.currentValue == SheetValue.PartiallyExpanded &&
      !sheetState.isAnimationRunning
    if (atRestPartial) {
      partialOffset = sheetState.requireOffset()
    }
  }
  return partialOffset
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BottomSheetContainer(
  onDismiss: () -> Unit,
  dismissible: Boolean,
  partiallyExpanded: Boolean,
  scrim: Scrim,
  modifier: Modifier = Modifier,
  body: @Composable ColumnScope.() -> Unit,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val viewportHeight = LocalWindowInfo.current.containerSize.height
  val enabledValues = if (partiallyExpanded) {
    setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded)
  } else {
    setOf(SheetValue.Hidden, SheetValue.Expanded)
  }
  val sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues)
  val partialOffset = if (partiallyExpanded) rememberPartialOffset(sheetState, viewportHeight) else 0f
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    sheetGesturesEnabled = dismissible,
    shape = GlorianaTheme.shapes.sheet,
    containerColor = colors.raised,
    contentColor = colors.text,
    tonalElevation = 0.dp,
    scrimColor = scrim.tinted,
    dragHandle = if (dismissible) ({ BottomSheetDefaults.DragHandle() }) else null,
    properties = ModalBottomSheetProperties(
      shouldDismissOnBackPress = dismissible,
      shouldDismissOnClickOutside = dismissible,
    ),
  ) {
    val top = if (dismissible) 0.dp else spacing.s24
    val contentModifier = if (partiallyExpanded) {
      modifier.fitVisibleSheetHeight(sheetState, dismissible, viewportHeight, partialOffset)
    } else {
      modifier
    }
    Column(
      contentModifier.padding(horizontal = GlorianaTheme.gutter).padding(top = top, bottom = spacing.s24),
      content = body,
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetOrDialog(
  onDismiss: () -> Unit,
  kind: DialogKind,
  dismissible: Boolean,
  partiallyExpanded: Boolean,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.(SheetStyle) -> Unit,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shapes = GlorianaTheme.shapes
  val scrim = Scrim(colors.scrim, colors.scrimAlpha)
  val style = GlorianaTheme.widthClass.sheetStyle
  val body: @Composable ColumnScope.() -> Unit = { content(style) }
  val dismiss = { if (dismissible) onDismiss() }
  if (style == SheetStyle.BottomSheet) {
    BottomSheetContainer(
      onDismiss = dismiss,
      dismissible = dismissible,
      partiallyExpanded = partiallyExpanded,
      scrim = scrim,
      modifier = modifier,
      body = body,
    )
    return
  }
  val panel = @Composable {
    ApplyDialogScrim(scrim)
    Column(
      modifier
        .padding(spacing.s24)
        .widthIn(max = DialogMaxWidth)
        .lookShadow(GlorianaTheme.shadows.elevated, shapes.panel)
        .background(colors.raised, shapes.panel)
        .padding(spacing.s24),
      content = body,
    )
  }
  val properties = dialogProperties(scrim, dismissible)
  when (kind) {
    DialogKind.Plain -> Dialog(dismiss, properties, panel)
    DialogKind.Alert -> BasicAlertDialog(dismiss, properties = properties, content = panel)
  }
}

@Composable
fun GlorianaSheet(
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  dismissible: Boolean = true,
  partiallyExpanded: Boolean = false,
  content: @Composable ColumnScope.() -> Unit,
) {
  SheetOrDialog(
    onDismiss = onDismiss,
    kind = DialogKind.Plain,
    dismissible = dismissible,
    partiallyExpanded = partiallyExpanded,
    modifier = modifier,
  ) { content() }
}

@Composable
fun SheetButtons(
  modifier: Modifier = Modifier,
  buttons: @Composable (Modifier) -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val stacked = GlorianaTheme.widthClass.sheetStyle == SheetStyle.BottomSheet
  FlowRow(
    modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(spacing.s8, Alignment.End),
    verticalArrangement = Arrangement.spacedBy(spacing.s8),
    maxItemsInEachRow = if (stacked) 1 else Int.MAX_VALUE,
  ) {
    buttons(if (stacked) Modifier.fillMaxWidth() else Modifier)
  }
}

class Confirmation(
  val title: String,
  val lines: List<String>,
  val confirmLabel: String,
  val cancelLabel: String? = null,
)

@Composable
fun GlorianaConfirmation(
  confirmation: Confirmation,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  busy: Boolean = false,
) {
  val cancelFocus = remember { FocusRequester() }
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val dismiss = { if (!busy) onDismiss() }
  SheetOrDialog(
    onDismiss = dismiss,
    kind = DialogKind.Alert,
    dismissible = !busy,
    partiallyExpanded = false,
    modifier = modifier,
  ) { style ->
    Text(confirmation.title, style = type.headlineSmall, color = GlorianaTheme.colors.text)
    confirmation.lines.forEach { line ->
      Text(line, Modifier.padding(top = spacing.s8), style = type.bodyMedium, color = GlorianaTheme.colors.textMuted)
    }
    val cancelLabel = confirmation.cancelLabel ?: stringResource(Res.string.cancel)
    val cancel = @Composable { buttonModifier: Modifier ->
      GlorianaButton(
        cancelLabel,
        dismiss,
        buttonModifier.focusRequester(cancelFocus),
        kind = ButtonKind.Ghost,
        enabled = !busy,
      )
    }
    val confirm = @Composable { buttonModifier: Modifier ->
      GlorianaButton(confirmation.confirmLabel, onConfirm, buttonModifier, kind = ButtonKind.Danger, enabled = !busy)
    }
    SheetButtons(Modifier.padding(top = spacing.s24)) { buttonModifier ->
      if (style == SheetStyle.BottomSheet) {
        confirm(buttonModifier)
        cancel(buttonModifier)
      } else {
        cancel(buttonModifier)
        confirm(buttonModifier)
      }
    }
    LaunchedEffect(Unit) { cancelFocus.requestFocus() }
  }
}
