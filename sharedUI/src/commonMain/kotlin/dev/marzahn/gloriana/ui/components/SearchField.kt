package dev.marzahn.gloriana.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

@Composable
internal fun searchShortcutHint(): String? = if (GlorianaTheme.widthClass.pointerDense) SEARCH_SHORTCUT else null

@Composable
fun SearchField(
  query: String,
  onQueryChange: (String) -> Unit,
  placeholder: String,
  modifier: Modifier = Modifier,
  @Suppress("UNUSED_PARAMETER") density: ListDensity = ListDensity.Screen,
  enabled: Boolean = true,
  onSearch: (() -> Unit)? = null,
  onEscapeWhenEmpty: (() -> Boolean)? = null,
  shortcutHint: String? = null,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val clearFocus = rememberClearFocus()
  val keyboardController = LocalSoftwareKeyboardController.current
  val interactionSource = remember { MutableInteractionSource() }
  val focused by interactionSource.collectIsFocusedAsState()
  val hovered by interactionSource.collectIsHoveredAsState()
  ClearFocusWhenImeCloses(focused)
  val submitSearch = {
    if (onSearch != null) {
      onSearch()
    } else {
      keyboardController?.hide()
      clearFocus()
    }
  }
  BasicTextField(
    value = query,
    onValueChange = onQueryChange,
    modifier = modifier
      .hoverable(interactionSource, enabled)
      .claimFocusPress(LocalFocusPresses.current)
      .testTag(SEARCH_FIELD_TEST_TAG)
      .semantics { if (shortcutHint != null) this[KeyShortcuts] = shortcutHint }
      .searchKeys(query, enabled, onQueryChange, submitSearch, onEscapeWhenEmpty, clearFocus),
    enabled = enabled,
    singleLine = true,
    textStyle = type.bodyLarge.copy(color = colors.text.disabledUnless(enabled)),
    cursorBrush = SolidColor(colors.accent),
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
    interactionSource = interactionSource,
    decorationBox = { field ->
      SearchFieldFrame(query, placeholder, enabled, focused, hovered, shortcutHint, onQueryChange, field)
    },
  )
}

private fun Modifier.searchKeys(
  query: String,
  enabled: Boolean,
  onQueryChange: (String) -> Unit,
  onSearch: () -> Unit,
  onEscapeWhenEmpty: (() -> Boolean)?,
  onClearFocus: () -> Unit,
): Modifier = onPreviewKeyEvent { event ->
  if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
  when (event.key) {
    Key.Escape -> {
      when {
        query.isNotEmpty() -> onQueryChange("")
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
  focused: Boolean,
  hovered: Boolean,
  shortcutHint: String?,
  onQueryChange: (String) -> Unit,
  field: @Composable () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val fadeSpec = if (GlorianaTheme.reducedMotion) snap<Float>() else GlorianaTheme.motion.fade { fast }
  val lookState = FieldLookState(enabled = enabled, focused = focused, hovered = hovered, isError = false)
  Row(
    Modifier
      .fieldSurface(lookState, shape = GlorianaTheme.shapes.pill)
      .heightIn(min = ElizabethTokens.targetTouch)
      .padding(start = ElizabethTokens.space16, end = ElizabethTokens.space8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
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
    AnimatedVisibility(
      visible = shortcutHint != null && enabled && query.isEmpty() && !focused,
      enter = fadeIn(fadeSpec),
      exit = fadeOut(fadeSpec),
    ) {
      if (shortcutHint != null) Kbd(shortcutHint)
    }
    AnimatedVisibility(
      visible = enabled && query.isNotEmpty(),
      enter = fadeIn(fadeSpec),
      exit = fadeOut(fadeSpec),
    ) {
      GlorianaIconButton(Res.drawable.ic_close, stringResource(Res.string.search_clear), { onQueryChange("") })
    }
  }
}
