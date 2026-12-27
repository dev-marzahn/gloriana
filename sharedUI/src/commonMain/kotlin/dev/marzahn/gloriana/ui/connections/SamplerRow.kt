package dev.marzahn.gloriana.ui.connections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.connection.Sampler
import dev.marzahn.gloriana.logic.connection.SamplerRange
import dev.marzahn.gloriana.ui.components.GlorianaSlider
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.SettingRow
import dev.marzahn.gloriana.ui.components.SliderAmount
import dev.marzahn.gloriana.ui.components.widthForTextSize
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private val SamplerFieldWidth = 96.dp

@Composable
fun SamplerRow(
  sampler: Sampler,
  range: SamplerRange,
  text: String,
  hint: String,
  errorText: String?,
  lastValid: Number?,
  onChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  controlModifier: Modifier = Modifier,
  enabled: Boolean = true,
  note: String? = null,
) {
  val name = stringResource(sampler.label)
  val scale = range.sliderScale()
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    if (scale == null) {
      SettingRow(name, AnnotatedString(hint), errorText, enabled = enabled) {
        GlorianaTextField(
          value = text,
          onValueChange = onChange,
          modifier = controlModifier.widthForTextSize(SamplerFieldWidth),
          enabled = enabled,
          error = errorText,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
      }
    } else {
      GlorianaSlider(
        name = name,
        hint = hint,
        amount = SliderAmount(
          text = text,
          value = (sampler.entry(text) as? SamplerEntry.Set)?.value?.toDouble(),
          lastValid = lastValid?.toDouble(),
        ),
        scale = scale,
        rangeText = rangeText(range),
        shown = { it.signed() },
        onType = onChange,
        onChange = { value -> onChange(value?.shown().orEmpty()) },
        amountModifier = controlModifier,
        error = errorText,
        enabled = enabled,
      )
    }
    if (note != null) Text(note, style = GlorianaTheme.type.material.bodySmall, color = GlorianaTheme.colors.textSubtle)
  }
}
