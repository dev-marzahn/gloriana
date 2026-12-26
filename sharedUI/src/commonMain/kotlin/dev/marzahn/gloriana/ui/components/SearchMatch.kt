package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.picker_clear_search
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

fun String.rangeOf(needle: String): IntRange? {
  val start = indexOf(needle, ignoreCase = true)
  return if (start < 0) null else start until start + needle.length
}

@Composable
@ReadOnlyComposable
fun highlighted(text: String, match: IntRange?): AnnotatedString {
  val accent = GlorianaTheme.colors.accentText
  return buildAnnotatedString {
    if (match == null) {
      append(text)
      return@buildAnnotatedString
    }
    append(text.substring(0, match.first))
    withStyle(SpanStyle(color = accent, fontWeight = FontWeight.W600)) { append(text.substring(match)) }
    append(text.substring(match.last + 1))
  }
}

@Composable
fun NoSearchMatch(text: String, onClear: () -> Unit, modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  Column(
    modifier.fillMaxWidth().padding(spacing.s24),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Text(text, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
    GlorianaButton(stringResource(Res.string.picker_clear_search), onClear, kind = ButtonKind.Ghost)
  }
}
