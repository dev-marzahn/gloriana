package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.dismiss
import dev.marzahn.gloriana.ui.resources.ic_close
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.ic_refresh_20
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val InfoIconSize = 20.dp

@Composable
fun InfoBox(
  icon: DrawableResource,
  text: StringResource,
  modifier: Modifier = Modifier,
  liveRegion: LiveRegionMode? = null,
) {
  val announced = liveRegion?.let { mode -> Modifier.semantics { this.liveRegion = mode } } ?: Modifier
  InfoCard(icon, modifier.then(announced)) {
    Text(stringResource(text), style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
  }
}

class NoteAction(
  val label: String,
  val onClick: () -> Unit,
  val icon: DrawableResource? = null,
  val spokenLabel: String? = null,
)

@Composable
@NonRestartableComposable
fun RetryNote(headline: String, detail: StringResource, modifier: Modifier = Modifier, onRetry: () -> Unit) {
  RetryNote(headline, detail, onRetry, otherAction = null, modifier)
}

@Composable
fun RetryNote(
  headline: String,
  detail: StringResource,
  onRetry: () -> Unit,
  otherAction: NoteAction?,
  modifier: Modifier = Modifier,
) {
  NoteCard(modifier) {
    NoteLine(boldThenPlain(headline, stringResource(detail)))
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
      verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
    ) {
      GlorianaButton(stringResource(Res.string.retry), onRetry, icon = Res.drawable.ic_refresh_20)
      otherAction?.let {
        GlorianaButton(it.label, it.onClick, kind = ButtonKind.Ghost, icon = it.icon, spokenLabel = it.spokenLabel)
      }
    }
  }
}

fun boldThenPlain(bold: String, plain: String?): AnnotatedString = boldThenPlain(AnnotatedString(bold), plain)

fun boldThenPlain(bold: AnnotatedString, plain: String?): AnnotatedString = buildAnnotatedString {
  withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(bold) }
  if (plain != null) append(" $plain")
}

@Composable
fun NoteLine(text: AnnotatedString, modifier: Modifier = Modifier) {
  Text(text, modifier, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.dangerText)
}

@Composable
fun NoteCard(
  modifier: Modifier = Modifier,
  onDismiss: (() -> Unit)? = null,
  dismissLabel: StringResource = Res.string.dismiss,
  content: @Composable ColumnScope.() -> Unit,
) {
  val colors = GlorianaTheme.colors
  val tone = CardTone(colors.dangerSoft, colors.dangerBorder, Res.drawable.ic_error, colors.dangerText)
  CardFrame(tone, onDismiss, dismissLabel, modifier, content)
}

@Composable
fun InfoLine(headline: AnnotatedString, detail: AnnotatedString?, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val line = buildAnnotatedString {
    withStyle(SpanStyle(color = colors.text, fontWeight = FontWeight.Medium)) { append(headline) }
    if (detail != null) {
      withStyle(SpanStyle(color = colors.textMuted)) {
        append(" ")
        append(detail)
      }
    }
  }
  Text(line, modifier, style = GlorianaTheme.type.material.bodyMedium)
}

enum class InfoTone {
  Plain,
  Failed,
}

@Composable
fun InfoCard(
  icon: DrawableResource,
  modifier: Modifier = Modifier,
  tone: InfoTone = InfoTone.Plain,
  onDismiss: (() -> Unit)? = null,
  dismissLabel: StringResource = Res.string.dismiss,
  content: @Composable ColumnScope.() -> Unit,
) {
  val colors = GlorianaTheme.colors
  val cardTone = when (tone) {
    InfoTone.Plain -> CardTone(colors.surface2, colors.borderSubtle, icon, colors.textMuted)
    InfoTone.Failed -> CardTone(colors.surface2, colors.dangerBorder, icon, colors.dangerText)
  }
  CardFrame(cardTone, onDismiss, dismissLabel, modifier, content)
}

private class CardTone(val fill: Color, val border: Color, val icon: DrawableResource, val iconTint: Color)

@Composable
private fun CardFrame(
  tone: CardTone,
  onDismiss: (() -> Unit)?,
  dismissLabel: StringResource,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  val endPadding = if (onDismiss == null) spacing.s12 else 0.dp
  Row(
    modifier
      .fillMaxWidth()
      .background(tone.fill, shape)
      .border(1.dp, tone.border, shape)
      .padding(start = spacing.s12, top = spacing.s12, bottom = spacing.s12, end = endPadding),
    horizontalArrangement = Arrangement.spacedBy(spacing.s10),
  ) {
    Icon(painterResource(tone.icon), null, Modifier.size(InfoIconSize), tint = tone.iconTint)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.s8), content = content)
    if (onDismiss != null) {
      val dismiss = stringResource(dismissLabel)
      GlorianaIconButton(Res.drawable.ic_close, dismiss, onDismiss, Modifier.align(Alignment.Top))
    }
  }
}
