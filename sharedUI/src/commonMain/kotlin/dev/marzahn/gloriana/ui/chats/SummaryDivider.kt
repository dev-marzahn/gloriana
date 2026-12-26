package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.tokens.CountKind
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.ui.components.RunningDot
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_settings_summary_first_due
import dev.marzahn.gloriana.ui.resources.chat_settings_summary_first_in
import dev.marzahn.gloriana.ui.resources.chat_settings_summary_first_overdue
import dev.marzahn.gloriana.ui.resources.ic_error_20
import dev.marzahn.gloriana.ui.resources.ic_summarize_20
import dev.marzahn.gloriana.ui.resources.log_estimate
import dev.marzahn.gloriana.ui.resources.summary_countdown_due
import dev.marzahn.gloriana.ui.resources.summary_countdown_messages
import dev.marzahn.gloriana.ui.resources.summary_countdown_messages_or_tokens
import dev.marzahn.gloriana.ui.resources.summary_countdown_overdue
import dev.marzahn.gloriana.ui.resources.summary_countdown_stopped
import dev.marzahn.gloriana.ui.resources.summary_countdown_writing
import dev.marzahn.gloriana.ui.resources.summary_divider_spoken
import dev.marzahn.gloriana.ui.resources.summary_divider_title
import dev.marzahn.gloriana.ui.resources.summary_layer_count
import dev.marzahn.gloriana.ui.resources.summary_open_click_label
import dev.marzahn.gloriana.ui.text.grouped
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.min

private val DividerIconSize = 16.dp
private val StatusIconSize = 14.dp
private val DividerMinHeight = 48.dp
private val LabelCentre = HorizontalAlignmentLine(::min)

private fun Modifier.marksLabelCentre(): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints)
  layout(placeable.width, placeable.height, mapOf(LabelCentre to placeable.height / 2)) {
    placeable.place(0, 0)
  }
}

@Composable
internal fun SummaryDivider(
  countdown: SummaryCountdownState,
  onOpenSummary: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val countdownText = countdownLine(countdown)
  val spoken = stringResource(Res.string.summary_divider_spoken, countdownText)
  val clickLabel = stringResource(Res.string.summary_open_click_label)
  Row(
    modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    val rule = Modifier.weight(1f).alignBy { it.measuredHeight / 2 }
    HorizontalDivider(rule, thickness = 1.dp, color = colors.border)
    Column(
      Modifier
        .alignBy(LabelCentre)
        .heightIn(min = DividerMinHeight)
        .pointerHoverIcon(PointerIcon.Hand)
        .tappable(GlorianaTheme.shapes.panel, role = Role.Button, onClickLabel = clickLabel, onClick = onOpenSummary)
        .semantics { contentDescription = spoken }
        .padding(horizontal = spacing.s12, vertical = spacing.s8),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(spacing.s6, Alignment.CenterVertically),
    ) {
      Column(
        Modifier.clearAndSetSemantics {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s6, Alignment.CenterVertically),
      ) {
        Row(
          Modifier.marksLabelCentre(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(spacing.s6),
        ) {
          Icon(
            painterResource(Res.drawable.ic_summarize_20),
            null,
            Modifier.size(DividerIconSize),
            tint = colors.textSubtle,
          )
          Text(
            stringResource(Res.string.summary_divider_title),
            style = type.labelMedium,
            color = colors.textMuted,
            textAlign = TextAlign.Center,
          )
        }
        CountdownRow(countdown, countdownText)
      }
    }
    HorizontalDivider(rule, thickness = 1.dp, color = colors.border)
  }
}

@Composable
private fun CountdownRow(countdown: SummaryCountdownState, text: String) {
  val colors = GlorianaTheme.colors
  val style = GlorianaTheme.type.material.labelSmall
  when (countdown) {
    SummaryCountdownState.Writing -> Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      RunningDot()
      Text(text, style = style, color = colors.accentText, textAlign = TextAlign.Center)
    }
    SummaryCountdownState.Overdue, SummaryCountdownState.Stopped -> Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
    ) {
      Icon(painterResource(Res.drawable.ic_error_20), null, Modifier.size(StatusIconSize), tint = colors.dangerText)
      Text(text, style = style, color = colors.dangerText, textAlign = TextAlign.Center)
    }
    is SummaryCountdownState.Counting, SummaryCountdownState.Due ->
      Text(text, style = style, color = colors.textSubtle, textAlign = TextAlign.Center)
  }
}

@Composable
internal fun countdownLine(countdown: SummaryCountdownState): String = when (countdown) {
  is SummaryCountdownState.Counting -> {
    val tokens = countdown.tokensUntilCut
    if (tokens == null) {
      pluralStringResource(
        Res.plurals.summary_countdown_messages,
        countdown.messagesUntilCut,
        countdown.messagesUntilCut,
      )
    } else {
      pluralStringResource(
        Res.plurals.summary_countdown_messages_or_tokens,
        countdown.messagesUntilCut,
        countdown.messagesUntilCut,
        markedTokens(tokens),
      )
    }
  }
  SummaryCountdownState.Writing -> stringResource(Res.string.summary_countdown_writing)
  SummaryCountdownState.Due -> stringResource(Res.string.summary_countdown_due)
  SummaryCountdownState.Overdue -> stringResource(Res.string.summary_countdown_overdue)
  SummaryCountdownState.Stopped -> stringResource(Res.string.summary_countdown_stopped)
}

@Composable
internal fun summaryRowValue(summary: ChatSummaryUi): String =
  if (summary.snippetCount > 0) {
    pluralStringResource(Res.plurals.summary_layer_count, summary.snippetCount, summary.snippetCount)
  } else {
    when (val countdown = summary.countdown) {
      is SummaryCountdownState.Counting -> pluralStringResource(
        Res.plurals.chat_settings_summary_first_in,
        countdown.messagesUntilCut,
        countdown.messagesUntilCut,
      )
      SummaryCountdownState.Writing, SummaryCountdownState.Stopped -> countdownLine(countdown)
      SummaryCountdownState.Due -> stringResource(Res.string.chat_settings_summary_first_due)
      SummaryCountdownState.Overdue -> stringResource(Res.string.chat_settings_summary_first_overdue)
    }
  }

@Composable
private fun markedTokens(count: TokenCount): String {
  val number = grouped(count.tokens)
  return when (count.kind) {
    CountKind.Exact -> number
    CountKind.Estimate -> stringResource(Res.string.log_estimate, number)
  }
}
