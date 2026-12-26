package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.slider_unset_value
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.withTabularFigures
import org.jetbrains.compose.resources.stringResource

private val LeastAmountWidth = 96.dp

internal const val SLIDER_VALUE_BOX_TAG = "slider-value-box"

internal const val MINUS_SIGN = '−'

internal fun String.withMinusSign(): String = replace('-', MINUS_SIGN)

internal fun String.toParseableNumber(): String = trim().replace(',', '.').replace(MINUS_SIGN, '-')

internal fun String.toFiniteNumberOrNull(): Double? =
  toParseableNumber().toDoubleOrNull()?.takeIf { it.isFinite() }

data class SliderAmount(
  val text: String,
  val value: Double?,
  val lastValid: Double?,
  val unit: String? = null,
  val canUnset: Boolean = true,
) {
  val canClear: Boolean get() = canUnset && text.isNotBlank()

  internal val restingText: String
    get() {
      val number = text.toFiniteNumberOrNull()
      return if (number != null && number < 0) text.withMinusSign() else text
    }

  internal fun state(scale: SliderScale): SliderState =
    SliderState.of(value ?: lastValid?.takeIf(scale::holds), scale)
}

private val SliderScale.keyboard: KeyboardType
  get() = when (step) {
    SliderStep.Whole -> if (range.start < 0) KeyboardType.NumberSigned else KeyboardType.Number
    SliderStep.Hundredth -> if (range.start < 0) KeyboardType.DecimalSigned else KeyboardType.Decimal
  }

internal class SliderEdits(
  private val amount: SliderAmount,
  private val scale: SliderScale,
  typing: MutableState<String?>,
  private val onType: (String) -> Unit,
  private val onChange: (Double?) -> Unit,
) {
  private var typed by typing
  val isTyping: Boolean get() = typed != null

  fun type(text: String) {
    typed = text
    onType(text)
  }

  fun move(next: Double?) {
    typed = null
    val changes = if (next == null) amount.canUnset else next != amount.value
    if (changes) onChange(next)
  }

  fun leave() {
    if (typed == amount.text && amount.value?.let(scale::holds) == true) onChange(amount.value)
    typed = null
  }
}

@Composable
internal fun SliderAmountField(
  name: String,
  amount: SliderAmount,
  scale: SliderScale,
  error: String?,
  enabled: Boolean,
  edits: SliderEdits,
  modifier: Modifier = Modifier,
) {
  val unset = stringResource(Res.string.slider_unset_value)
  GlorianaTextField(
    text = rememberFieldText(amount.text, edits::type),
    modifier = modifier
      .testTag(SLIDER_VALUE_BOX_TAG)
      .upToHalfTheSlider()
      .width(IntrinsicSize.Max)
      .semantics { contentDescription = name }
      .onFocusChanged { if (!it.isFocused) edits.leave() },
    enabled = enabled,
    placeholderSlot = { FieldPlaceholder(unset, Modifier.fillMaxWidth()) },
    error = error,
    textStyle = GlorianaTheme.type.material.labelLarge.withTabularFigures().copy(textAlign = TextAlign.End),
    keyboardOptions = KeyboardOptions(keyboardType = scale.keyboard),
    suffix = amount.unit,
    restingText = amount.restingText,
  )
}

private fun Modifier.upToHalfTheSlider(): Modifier = layout { box, slider ->
  val least = LeastAmountWidth.roundToPx()
  val most = if (slider.hasBoundedWidth) maxOf(least, slider.maxWidth / 2) else Constraints.Infinity
  val placeable = box.measure(slider.copy(minWidth = least, maxWidth = most))
  layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}
