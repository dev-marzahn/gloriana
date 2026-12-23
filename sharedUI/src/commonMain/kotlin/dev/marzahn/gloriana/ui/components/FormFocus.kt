package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
internal expect fun isPlatformImeVisible(): Boolean

@Composable
internal expect fun rememberClearFocus(): () -> Unit

private const val IME_HANDOFF_SETTLE_BOUND_MILLIS = 250L

internal class HandoffWindow {
  private var inFlight by mutableIntStateOf(0)
  var generation by mutableIntStateOf(0)
    private set

  val active: Boolean
    get() = inFlight > 0

  fun begin() {
    inFlight++
    generation++
  }

  fun waitAgainFromKeyboardHiding() {
    generation++
  }

  fun settle() {
    if (inFlight > 0) inFlight--
  }

  suspend fun awaitExpiry() {
    val startedAt = generation
    if (startedAt == 0) return
    delay(IME_HANDOFF_SETTLE_BOUND_MILLIS)
    if (generation == startedAt) inFlight = 0
  }
}

internal class FocusPressScope {
  var claimedByField: Boolean = false
  val park = FocusPark()
  val handoff = HandoffWindow()
}

internal class FocusPark {
  val requester = FocusRequester()
  private var state by mutableStateOf(ParkState.Idle)

  val canFocus: Boolean
    get() = state != ParkState.Idle

  fun park(): Boolean {
    if (state == ParkState.Parked) return true
    state = ParkState.Parking
    requester.requestFocus()
    if (state != ParkState.Parked) state = ParkState.Idle
    return state == ParkState.Parked
  }

  fun onFocusChanged(isFocused: Boolean) {
    state = if (isFocused) ParkState.Parked else ParkState.Idle
  }

  private enum class ParkState { Idle, Parking, Parked }
}

internal val LocalFocusPresses = staticCompositionLocalOf<FocusPressScope?> { null }
internal val LocalFormFields = staticCompositionLocalOf<FormFields?> { null }
internal val LocalImeVisible = compositionLocalOf { false }
internal val LocalFieldEscape = staticCompositionLocalOf<(() -> Unit) -> Boolean> {
  { clearFocus ->
    clearFocus()
    true
  }
}

@Stable
internal class FormFields {
  private var nextId = 0
  private val entries = LinkedHashMap<Int, FieldEntry>()
  private var orderedIds by mutableStateOf<List<Int>>(emptyList())

  fun allocateId(): Int = nextId++

  fun register(id: Int, focus: () -> Unit) {
    val existing = entries[id]
    if (existing != null) {
      existing.focus = focus
    } else {
      entries[id] = FieldEntry(id, focus)
      refreshOrder()
    }
  }

  fun unregister(id: Int) {
    if (entries.remove(id) != null) refreshOrder()
  }

  fun updatePosition(id: Int, top: Float, left: Float) {
    val entry = entries[id] ?: return
    val topInt = top.roundToInt()
    val leftInt = left.roundToInt()
    if (entry.positioned && entry.top == topInt && entry.left == leftInt) return
    entry.top = topInt
    entry.left = leftInt
    entry.positioned = true
    refreshOrder()
  }

  fun hasNextAfter(id: Int): Boolean = nextEntryAfter(id) != null

  fun focusNextAfter(id: Int, beforeFocus: () -> Unit = {}) {
    val next = nextEntryAfter(id) ?: return
    beforeFocus()
    next.focus()
  }

  private fun nextEntryAfter(id: Int): FieldEntry? {
    val ids = orderedIds
    val index = ids.indexOf(id)
    return if (index >= 0 && index < ids.lastIndex) entries[ids[index + 1]] else null
  }

  private fun refreshOrder() {
    val sorted = entries.values
      .sortedWith(compareBy({ !it.positioned }, { it.top }, { it.left }, { it.id }))
      .map { it.id }
    if (sorted != orderedIds) orderedIds = sorted
  }

  private class FieldEntry(
    val id: Int,
    var focus: () -> Unit,
    var positioned: Boolean = false,
    var top: Int = 0,
    var left: Int = 0,
  )
}

@Composable
internal fun WindowFocusHost(
  onImeVisibleChange: ((Boolean) -> Unit)? = null,
  content: @Composable (Modifier) -> Unit,
) {
  val scope = remember { FocusPressScope() }
  val imeVisible = isPlatformImeVisible()
  LaunchedEffect(scope.handoff.generation) { scope.handoff.awaitExpiry() }
  if (onImeVisibleChange != null) {
    SideEffect { onImeVisibleChange(imeVisible) }
  }
  CompositionLocalProvider(
    LocalFocusPresses provides scope,
    LocalImeVisible provides imeVisible,
  ) {
    val clearFocus = rememberClearFocus()
    val hostModifier = Modifier
      .clearFocusOnOutsidePress(scope, clearFocus)
      .focusRequester(scope.park.requester)
      .focusProperties { canFocus = scope.park.canFocus }
      .onFocusChanged { scope.park.onFocusChanged(it.isFocused) }
      .focusTarget()
    content(hostModifier)
  }
}

@Composable
internal fun DialogFocusHost(
  onDismiss: (() -> Unit)?,
  onImeVisibleChange: ((Boolean) -> Unit)? = null,
  content: @Composable (Modifier) -> Unit,
) {
  WindowFocusHost(onImeVisibleChange = onImeVisibleChange) { host ->
    CompositionLocalProvider(LocalFieldEscape provides { false }) {
      FormScope { content(Modifier.dismissOnEscape(onDismiss).then(host)) }
    }
  }
}

@Composable
internal fun FormScope(content: @Composable () -> Unit) {
  val fields = remember { FormFields() }
  CompositionLocalProvider(LocalFormFields provides fields, content = content)
}

@Composable
internal fun rememberFormFieldRegistration(active: Boolean, onFocus: () -> Unit): FormFieldRegistration {
  val fields = LocalFormFields.current ?: return FormFieldRegistration.None
  val presses = LocalFocusPresses.current
  val currentFocus by rememberUpdatedState(onFocus)
  val id = remember(fields) { fields.allocateId() }
  DisposableEffect(fields, id, active) {
    if (active) fields.register(id) { currentFocus() }
    onDispose { fields.unregister(id) }
  }
  return if (!active) {
    FormFieldRegistration.None
  } else {
    val positionModifier = Modifier.onGloballyPositioned { coordinates ->
      val origin = coordinates.positionInRoot()
      fields.updatePosition(id, origin.y, origin.x)
    }
    FormFieldRegistration(
      hasNext = fields.hasNextAfter(id),
      focusNext = { fields.focusNextAfter(id) { presses?.handoff?.begin() } },
      modifier = positionModifier,
    )
  }
}

internal class FormFieldRegistration(
  val hasNext: Boolean,
  val focusNext: () -> Unit,
  val modifier: Modifier,
) {
  companion object {
    val None = FormFieldRegistration(hasNext = false, focusNext = {}, modifier = Modifier)
  }
}

@Composable
internal fun ClearFocusWhen(active: Boolean) {
  val clearFocus = rememberClearFocus()
  val keyboard = LocalSoftwareKeyboardController.current
  LaunchedEffect(active) {
    if (active) {
      clearFocus()
      keyboard?.hide()
    }
  }
}

private sealed interface ImeFocusState {
  data object Idle : ImeFocusState
  data object Visible : ImeFocusState
  data class HandoffDip(val wasVisible: Boolean) : ImeFocusState

  val clearWhenHidden: Boolean
    get() = this == Visible || (this as? HandoffDip)?.wasVisible == true
}

@Composable
internal fun ClearFocusWhenImeCloses(focused: Boolean) {
  val imeVisible = LocalImeVisible.current
  val handoff = LocalFocusPresses.current?.handoff
  val handoffActive = handoff?.active == true
  val clearFocus = rememberClearFocus()
  var state by remember { mutableStateOf<ImeFocusState>(ImeFocusState.Idle) }
  LaunchedEffect(focused, imeVisible, handoffActive) {
    when {
      !focused -> state = ImeFocusState.Idle
      imeVisible -> {
        if (state is ImeFocusState.HandoffDip) handoff?.settle()
        state = ImeFocusState.Visible
      }
      handoffActive -> if (state !is ImeFocusState.HandoffDip) {
        val keyboardHid = state == ImeFocusState.Visible
        if (keyboardHid) handoff.waitAgainFromKeyboardHiding()
        state = ImeFocusState.HandoffDip(wasVisible = keyboardHid)
      }
      else -> {
        val shouldClear = state.clearWhenHidden
        state = ImeFocusState.Idle
        if (shouldClear) clearFocus()
      }
    }
  }
}

internal fun Modifier.clearFocusOnOutsidePress(scope: FocusPressScope, clearFocus: () -> Unit): Modifier =
  pointerInput(scope, clearFocus) {
    awaitPointerEventScope {
      while (true) {
        val initial = awaitPointerEvent(PointerEventPass.Initial)
        val newPress = initial.type == PointerEventType.Press &&
          initial.changes.any { it.changedToDownIgnoreConsumed() }
        if (newPress) {
          scope.claimedByField = false
          awaitPointerEvent(PointerEventPass.Final)
          if (!scope.claimedByField) clearFocus()
        }
      }
    }
  }

internal fun Modifier.claimFocusPress(scope: FocusPressScope?): Modifier = if (scope == null) {
  this
} else {
  pointerInput(scope) {
    awaitPointerEventScope {
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.type == PointerEventType.Press) scope.claimedByField = true
      }
    }
  }
}

private fun Modifier.dismissOnEscape(onDismiss: (() -> Unit)?): Modifier = if (onDismiss == null) {
  this
} else {
  onKeyEvent { event ->
    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
      onDismiss()
      true
    } else {
      false
    }
  }
}
