package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.ic_search
import dev.marzahn.gloriana.ui.resources.search_clear
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

const val SEARCH_FIELD_TEST_TAG = "search-field"

internal val KeyShortcuts = SemanticsPropertyKey<String>("KeyShortcuts")
private const val SEARCH_SHORTCUT = "/"
private val ClearButtonSize = ElizabethTokens.targetDense

@Composable
@ReadOnlyComposable
internal fun searchShortcutHint(): String? = if (GlorianaTheme.widthClass.pointerDense) SEARCH_SHORTCUT else null

@Composable
fun SearchField(
  query: String,
  onQueryChange: (String) -> Unit,
  placeholder: String,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  onSearch: (() -> Unit)? = null,
  onEscapeWhenEmpty: (() -> Boolean)? = null,
  answer: PageAnswer = PageAnswer.Later(),
  shortcutHint: String? = null,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val clearFocus = rememberClearFocus()
  val keyboardController = LocalSoftwareKeyboardController.current
  val interactionSource = remember { MutableInteractionSource() }
  val focused by interactionSource.collectIsFocusedAsState()
  ClearFocusWhenImeCloses(focused)
  val submitSearch = {
    if (onSearch != null) {
      onSearch()
    } else {
      keyboardController?.hide()
      clearFocus()
    }
  }
  val text = rememberFieldText(query, onQueryChange, answer)
  BasicTextField(
    state = text.state,
    modifier = modifier
      .hoverable(interactionSource, enabled)
      .claimFocusPress(LocalFocusPresses.current)
      .testTag(SEARCH_FIELD_TEST_TAG)
      .semantics { if (shortcutHint != null) this[KeyShortcuts] = shortcutHint }
      .searchKeys(text, enabled, submitSearch, onEscapeWhenEmpty, clearFocus)
      .reportingUndo(text, editable = enabled)
      .noticingFocus(text),
    enabled = enabled,
    inputTransformation = text.reportsTyping,
    lineLimits = TextFieldLineLimits.SingleLine,
    textStyle = type.bodyLarge.copy(color = colors.text.disabledUnless(enabled)),
    cursorBrush = SolidColor(colors.accent),
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    onKeyboardAction = { submitSearch() },
    interactionSource = interactionSource,
    decorator = { field ->
      SearchFieldFrame(query, placeholder, enabled, interactionSource, shortcutHint, text::clear, field)
    },
  )
}

private fun FieldText.clear() = enter(TextFieldValue())

private fun Modifier.searchKeys(
  text: FieldText,
  enabled: Boolean,
  onSearch: () -> Unit,
  onEscapeWhenEmpty: (() -> Boolean)?,
  onClearFocus: () -> Unit,
): Modifier = onPreviewKeyEvent { event ->
  if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
  when (event.key) {
    Key.Escape -> {
      when {
        text.shown.text.isNotEmpty() -> text.clear()
        onEscapeWhenEmpty?.invoke() == true -> Unit
        else -> onClearFocus()
      }
      true
    }
    Key.Enter, Key.NumPadEnter -> enabled.also { if (it) onSearch() }
    else -> false
  }
}

@Composable
private fun SearchFieldFrame(
  query: String,
  placeholder: String,
  enabled: Boolean,
  interactionSource: InteractionSource,
  shortcutHint: String?,
  onClear: () -> Unit,
  field: @Composable () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val focused by interactionSource.collectIsFocusedAsState()
  val fade = if (GlorianaTheme.reducedMotion) snap<Float>() else GlorianaTheme.motion.fade { fast }
  Row(
    Modifier
      .fieldSurface(interactionSource, GlorianaTheme.shapes.pill, enabled)
      .heightIn(min = ElizabethTokens.targetTouch)
      .padding(start = ElizabethTokens.space16, end = ElizabethTokens.space8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    Icon(
      painterResource(Res.drawable.ic_search),
      null,
      Modifier.size(ElizabethTokens.iconSmall),
      tint = colors.text.disabledUnless(enabled),
    )
    Box(Modifier.weight(1f)) {
      if (query.isEmpty()) {
        Text(
          placeholder,
          style = type.bodyLarge,
          color = colors.textSubtle.disabledUnless(enabled),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      field()
    }
    if (shortcutHint != null) {
      AnimatedVisibility(enabled && query.isEmpty() && !focused, enter = fadeIn(fade), exit = fadeOut(fade)) {
        Kbd(shortcutHint)
      }
    }
    AnimatedVisibility(enabled && query.isNotEmpty(), enter = fadeIn(fade), exit = fadeOut(fade)) {
      GlorianaIconButton(
        Res.drawable.ic_close,
        stringResource(Res.string.search_clear),
        onClear,
        Modifier.drawnAt(ClearButtonSize),
        size = ClearButtonSize,
      )
    }
  }
}
