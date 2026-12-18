package dev.marzahn.gloriana.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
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

@Composable
internal expect fun isPlatformImeVisible(): Boolean

@Composable
internal expect fun rememberClearFocus(): () -> Unit

internal class FocusPressScope {
  var claimedByField: Boolean = false
  val park = FocusPark()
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

  fun hasNextAfter(id: Int): Boolean {
    val ids = orderedIds
    val index = ids.indexOf(id)
    return index >= 0 && index < ids.lastIndex
  }

  fun focusNextAfter(id: Int) {
    val ids = orderedIds
    val index = ids.indexOf(id)
    val next = if (index >= 0 && index < ids.lastIndex) entries[ids[index + 1]] else null
    next?.focus?.invoke()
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
      focusNext = { fields.focusNextAfter(id) },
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

@Composable
internal fun ClearFocusWhenImeCloses(focused: Boolean) {
  val imeVisible = LocalImeVisible.current
  val clearFocus = rememberClearFocus()
  var wasVisibleWhileFocused by remember { mutableStateOf(false) }
  LaunchedEffect(focused, imeVisible) {
    when {
      !focused -> wasVisibleWhileFocused = false
      imeVisible -> wasVisibleWhileFocused = true
      wasVisibleWhileFocused -> {
        wasVisibleWhileFocused = false
        clearFocus()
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
