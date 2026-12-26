package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.deleting
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.MotionSpring
import dev.marzahn.gloriana.ui.theme.SheetStyle
import dev.marzahn.gloriana.ui.theme.lookShadow
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private val DialogMaxWidth = 480.dp
private val DragHandleHeight = 48.dp

sealed interface SheetRest {
  data object Full : SheetRest
  sealed interface PartiallyExpanded : SheetRest
  data object Partial : PartiallyExpanded
  data object HeldPartial : PartiallyExpanded
}

private enum class DialogKind { Plain, Alert }

internal enum class PartialOpeningPhase { Opening, RedirectToPartial, Settled }

internal sealed interface PartialSheetLayout {
  data object Unconstrained : PartialSheetLayout
  data class Bounded(
    val measureMinHeight: Int,
    val measureMaxHeight: Int,
    val layoutHeight: Int,
    val openingGuardInset: Int = 0,
  ) : PartialSheetLayout
}

internal data class SheetGeometry(
  val viewportHeight: Int,
  val topInset: Int,
  val bottomInset: Int,
  val dragHandleHeight: Int,
)

internal fun contentTop(offset: Float, topInset: Int): Int = maxOf(offset.roundToInt(), topInset)

private class SheetMotionScheme(
  private val base: MotionScheme,
  private val travel: MotionSpring,
) : MotionScheme by base {
  override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = travel.spec()

  override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = travel.spec()

  override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = travel.spec()
}

@OptIn(ExperimentalMaterial3Api::class)
internal data class SheetOpeningSnapshot(
  val hasPartial: Boolean,
  val current: SheetValue,
  val target: SheetValue,
  val animating: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
internal class PartialSheetState(
  initialOffset: Float,
  private val rest: SheetRest.PartiallyExpanded,
) {
  var partialOffset by mutableStateOf(initialOffset)
  var phase by mutableStateOf(PartialOpeningPhase.Opening)

  suspend fun onSnapshot(snap: SheetOpeningSnapshot, partialExpand: suspend () -> Unit) {
    when (phase) {
      PartialOpeningPhase.Settled -> Unit
      PartialOpeningPhase.Opening -> handleOpening(snap, partialExpand)
      PartialOpeningPhase.RedirectToPartial -> if (snap.hasPartial) redirectToPartial(partialExpand)
    }
  }

  fun layoutFor(
    hasPartial: Boolean,
    sheetOffset: () -> Float,
    constraints: Constraints,
    geometry: SheetGeometry,
    naturalHeight: () -> Int,
  ): PartialSheetLayout {
    if (geometry.viewportHeight <= 0) return PartialSheetLayout.Unconstrained
    val threshold = partialAnchorThresholdHeight(geometry.viewportHeight, geometry.dragHandleHeight)
      .coerceIn(constraints.minHeight, constraints.maxHeight)
    val visibleHeight: (Float, Int) -> Int = { offset, maxHeight ->
      (
        geometry.viewportHeight -
          geometry.bottomInset -
          contentTop(offset, geometry.topInset) -
          geometry.dragHandleHeight
        )
        .coerceIn(constraints.minHeight, maxHeight)
    }
    return if (phase != PartialOpeningPhase.Settled) {
      val guardInset = if (hasPartial) {
        (geometry.viewportHeight / 2f - sheetOffset()).roundToInt().coerceAtLeast(0)
      } else {
        0
      }
      when (rest) {
        SheetRest.HeldPartial -> {
          val height = visibleHeight(geometry.viewportHeight / 2f, threshold)
          PartialSheetLayout.Bounded(height, height, threshold, guardInset)
        }
        SheetRest.Partial -> {
          val capped = naturalHeight().coerceAtMost(threshold)
          PartialSheetLayout.Bounded(constraints.minHeight, capped, capped, guardInset)
        }
      }
    } else {
      when (rest) {
        SheetRest.HeldPartial -> {
          val layoutHeight = maxOf(naturalHeight(), threshold)
          val visibleMaxHeight = visibleHeight(sheetOffset().coerceAtMost(partialOffset), layoutHeight)
          PartialSheetLayout.Bounded(visibleMaxHeight, visibleMaxHeight, layoutHeight)
        }
        SheetRest.Partial -> {
          if (!hasPartial) {
            PartialSheetLayout.Unconstrained
          } else {
            val layoutHeight = naturalHeight()
            val visibleMaxHeight = visibleHeight(sheetOffset().coerceAtMost(partialOffset), layoutHeight)
            PartialSheetLayout.Bounded(constraints.minHeight, visibleMaxHeight, layoutHeight)
          }
        }
      }
    }
  }

  private suspend fun handleOpening(snap: SheetOpeningSnapshot, partialExpand: suspend () -> Unit) {
    val openingStarted = snap.animating || snap.current != SheetValue.Hidden
    when {
      !snap.hasPartial && openingStarted -> phase = PartialOpeningPhase.RedirectToPartial
      snap.hasPartial && snap.current == SheetValue.PartiallyExpanded -> phase = PartialOpeningPhase.Settled
      snap.hasPartial &&
        (snap.current == SheetValue.Expanded || (snap.animating && snap.target == SheetValue.Expanded)) ->
        redirectToPartial(partialExpand)
    }
  }

  private suspend fun redirectToPartial(partialExpand: suspend () -> Unit) {
    try {
      partialExpand()
    } finally {
      phase = PartialOpeningPhase.Settled
    }
  }
}

private fun partialAnchorThresholdHeight(viewportHeight: Int, dragHandleHeight: Int): Int =
  viewportHeight / 2 - dragHandleHeight + 1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Modifier.fitVisibleSheetHeight(
  sheetState: SheetState,
  dismissible: Boolean,
  viewportHeight: Int,
  windowInsets: WindowInsets,
  partial: PartialSheetState,
): Modifier {
  val density = LocalDensity.current
  val geometry = SheetGeometry(
    viewportHeight = viewportHeight,
    topInset = windowInsets.getTop(density),
    bottomInset = windowInsets.getBottom(density),
    dragHandleHeight = if (dismissible) with(density) { DragHandleHeight.roundToPx() } else 0,
  )
  return onceLaidOut(partial, sheetState, viewportHeight, sheetState.currentValue, sheetState.isAnimationRunning) {
    val atRestPartial = sheetState.hasPartiallyExpandedState &&
      sheetState.currentValue == SheetValue.PartiallyExpanded &&
      !sheetState.isAnimationRunning
    if (atRestPartial) {
      partial.partialOffset = sheetState.requireOffset()
    }
  }.layout { measurable, constraints ->
    val plan = partial.layoutFor(
      hasPartial = sheetState.hasPartiallyExpandedState,
      sheetOffset = sheetState::requireOffset,
      constraints = constraints,
      geometry = geometry,
    ) {
      measurable.maxIntrinsicHeight(constraints.maxWidth).coerceIn(constraints.minHeight, constraints.maxHeight)
    }
    when (plan) {
      PartialSheetLayout.Unconstrained -> {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
      }
      is PartialSheetLayout.Bounded -> {
        val placeable = measurable.measure(
          constraints.copy(minHeight = plan.measureMinHeight, maxHeight = plan.measureMaxHeight),
        )
        layout(placeable.width, plan.layoutHeight) { placeable.placeRelative(0, plan.openingGuardInset) }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberPartialSheetState(
  sheetState: SheetState,
  viewportHeight: Int,
  rest: SheetRest.PartiallyExpanded,
): PartialSheetState {
  val state = remember(sheetState, rest) { PartialSheetState(viewportHeight / 2f, rest) }
  SideEffect(state, viewportHeight, sheetState.hasPartiallyExpandedState) {
    state.partialOffset = viewportHeight / 2f
  }
  LaunchedEffect(state, sheetState) {
    snapshotFlow {
      SheetOpeningSnapshot(
        hasPartial = sheetState.hasPartiallyExpandedState,
        current = sheetState.currentValue,
        target = sheetState.targetValue,
        animating = sheetState.isAnimationRunning,
      )
    }.collect { snap -> state.onSnapshot(snap) { sheetState.partialExpand() } }
  }
  return state
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BottomSheetContainer(
  onDismiss: () -> Unit,
  dismissible: Boolean,
  rest: SheetRest,
  scrim: Scrim,
  windowInsets: WindowInsets,
  modifier: Modifier = Modifier,
  body: @Composable ColumnScope.() -> Unit,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val viewportHeight = LocalWindowInfo.current.containerSize.height
  val enabledValues = when (rest) {
    SheetRest.Full -> setOf(SheetValue.Hidden, SheetValue.Expanded)
    is SheetRest.PartiallyExpanded -> setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded)
  }
  val outerMotionScheme = MaterialTheme.motionScheme
  val travel = GlorianaTheme.motion.spatial.default
  val sheetMotionScheme = remember(outerMotionScheme, travel) { SheetMotionScheme(outerMotionScheme, travel) }
  var imeVisible by remember { mutableStateOf(false) }
  MaterialTheme(motionScheme = sheetMotionScheme) {
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues)
    val partial = when (rest) {
      SheetRest.Full -> null
      is SheetRest.PartiallyExpanded -> rememberPartialSheetState(sheetState, viewportHeight, rest)
    }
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
      contentWindowInsets = { windowInsets },
      properties = ModalBottomSheetProperties(
        shouldDismissOnBackPress = dismissible && !imeVisible,
        shouldDismissOnClickOutside = dismissible,
      ),
    ) {
      EdgeToEdgeDialogBars()
      MaterialTheme(motionScheme = outerMotionScheme) {
        val top = if (dismissible) 0.dp else spacing.s24
        val contentModifier = if (partial != null) {
          modifier.fitVisibleSheetHeight(sheetState, dismissible, viewportHeight, windowInsets, partial)
        } else {
          modifier
        }
        DialogFocusHost(onDismiss.takeIf { dismissible }, onImeVisibleChange = { imeVisible = it }) { host ->
          Column(
            contentModifier
              .then(host)
              .padding(horizontal = GlorianaTheme.gutter)
              .padding(top = top, bottom = spacing.s24),
            verticalArrangement = if (rest == SheetRest.HeldPartial) Arrangement.SpaceBetween else Arrangement.Top,
            content = body,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetOrDialog(
  onDismiss: () -> Unit,
  kind: DialogKind,
  dismissible: Boolean,
  rest: SheetRest,
  modifier: Modifier = Modifier,
  windowInsets: WindowInsets = BottomSheetDefaults.modalWindowInsets,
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
      rest = rest,
      scrim = scrim,
      windowInsets = windowInsets,
      modifier = modifier,
      body = body,
    )
    return
  }
  val panel = @Composable {
    ApplyDialogScrim(scrim)
    DialogFocusHost(onDismiss = dismiss.takeIf { dismissible }) { host ->
      Column(
        modifier
          .then(host)
          .padding(spacing.s24)
          .widthIn(max = DialogMaxWidth)
          .lookShadow(GlorianaTheme.shadows.overlay, shapes.panel)
          .background(colors.raised, shapes.panel)
          .padding(spacing.s24),
        content = body,
      )
    }
  }
  val properties = dialogProperties(scrim, dismissible)
  when (kind) {
    DialogKind.Plain -> Dialog(dismiss, properties, panel)
    DialogKind.Alert -> BasicAlertDialog(dismiss, properties = properties, content = panel)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlorianaSheet(
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  dismissible: Boolean = true,
  rest: SheetRest = SheetRest.Full,
  windowInsets: WindowInsets = BottomSheetDefaults.modalWindowInsets,
  content: @Composable ColumnScope.() -> Unit,
) {
  SheetOrDialog(
    onDismiss = onDismiss,
    kind = DialogKind.Plain,
    dismissible = dismissible,
    rest = rest,
    modifier = modifier,
    windowInsets = windowInsets,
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
fun deletingLabel(deleting: Boolean): String? = stringResource(Res.string.deleting).takeIf { deleting }

@Composable
fun GlorianaConfirmation(
  confirmation: Confirmation,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  busyLabel: String? = null,
) {
  val busy = busyLabel != null
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val dismiss = { if (!busy) onDismiss() }
  SheetOrDialog(
    onDismiss = dismiss,
    kind = DialogKind.Alert,
    dismissible = !busy,
    rest = SheetRest.Full,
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
        buttonModifier.focusOnceLaidOut(),
        kind = ButtonKind.Ghost,
        enabled = !busy,
      )
    }
    val confirm = @Composable { buttonModifier: Modifier ->
      GlorianaButton(
        busyLabel ?: confirmation.confirmLabel,
        onConfirm,
        buttonModifier,
        kind = ButtonKind.Danger,
        enabled = !busy,
      )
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
  }
}
