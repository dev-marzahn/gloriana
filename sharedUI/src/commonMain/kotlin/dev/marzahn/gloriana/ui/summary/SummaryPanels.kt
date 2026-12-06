package dev.marzahn.gloriana.ui.summary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.summary.SummaryCountdown
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.ui.chats.logId
import dev.marzahn.gloriana.ui.chats.summaryFailureReason
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.EmptyState
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.components.SkeletonSurface
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.code
import dev.marzahn.gloriana.ui.components.slot
import dev.marzahn.gloriana.ui.components.spliced
import dev.marzahn.gloriana.ui.components.textWith
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_error_20
import dev.marzahn.gloriana.ui.resources.ic_receipt_long
import dev.marzahn.gloriana.ui.resources.ic_refresh_20
import dev.marzahn.gloriana.ui.resources.ic_summarize_20
import dev.marzahn.gloriana.ui.resources.ic_tune_20
import dev.marzahn.gloriana.ui.resources.ic_warning
import dev.marzahn.gloriana.ui.resources.see_the_log
import dev.marzahn.gloriana.ui.resources.summary_chat_read_only
import dev.marzahn.gloriana.ui.resources.summary_countdown_due
import dev.marzahn.gloriana.ui.resources.summary_countdown_messages
import dev.marzahn.gloriana.ui.resources.summary_countdown_overdue
import dev.marzahn.gloriana.ui.resources.summary_countdown_writing
import dev.marzahn.gloriana.ui.resources.summary_empty_heading
import dev.marzahn.gloriana.ui.resources.summary_empty_text
import dev.marzahn.gloriana.ui.resources.summary_empty_text_due
import dev.marzahn.gloriana.ui.resources.summary_open_preset
import dev.marzahn.gloriana.ui.resources.summary_open_settings
import dev.marzahn.gloriana.ui.resources.summary_try_now
import dev.marzahn.gloriana.ui.resources.summary_trying
import dev.marzahn.gloriana.ui.resources.summary_verbatim_count
import dev.marzahn.gloriana.ui.resources.summary_warning_failed
import dev.marzahn.gloriana.ui.resources.summary_warning_failed_because
import dev.marzahn.gloriana.ui.resources.summary_warning_failed_detail
import dev.marzahn.gloriana.ui.resources.summary_warning_no_connection
import dev.marzahn.gloriana.ui.resources.summary_warning_no_connection_detail
import dev.marzahn.gloriana.ui.resources.summary_warning_preset_left_out
import dev.marzahn.gloriana.ui.resources.summary_warning_preset_left_out_detail
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val StatusIconSize = 20.dp
private val OverdueIconSize = 14.dp
private val SkeletonStatusHeight = 72.dp
private val SkeletonSnippetHeight = 148.dp
private const val SUMMARY_MACRO = "{{summary}}"

@Composable
internal fun SummaryStatusPanel(
  page: SummaryPage,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  PanelFrame(modifier) {
    Column(
      Modifier.fillMaxWidth().padding(horizontal = spacing.s16, vertical = spacing.s14),
      verticalArrangement = Arrangement.spacedBy(spacing.s10),
    ) {
      Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
      ) {
        Icon(
          painterResource(Res.drawable.ic_summarize_20),
          contentDescription = null,
          modifier = Modifier.size(StatusIconSize),
          tint = colors.textMuted,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
          val count = page.countdown.countedMessages
          Text(
            pluralStringResource(Res.plurals.summary_verbatim_count, count, count),
            style = GlorianaTheme.type.material.bodyLarge,
            color = colors.text,
          )
          StatusSubtitle(page)
        }
      }
      GlorianaButton(
        stringResource(Res.string.destination_settings),
        onOpenSettings,
        kind = ButtonKind.Ghost,
        icon = Res.drawable.ic_tune_20,
      )
    }
  }
}

@Composable
private fun StatusSubtitle(page: SummaryPage) {
  val colors = GlorianaTheme.colors
  val bodyMedium = GlorianaTheme.type.material.bodyMedium
  when {
    page.readOnly -> Text(
      stringResource(Res.string.summary_chat_read_only),
      style = bodyMedium,
      color = colors.textMuted,
    )
    page.running -> RunningLine(stringResource(Res.string.summary_countdown_writing))
    page.chatFailure != null && page.countdown.cutDueByCount -> OverdueLine()
    page.countdown.cutDueByCount -> Text(
      stringResource(Res.string.summary_countdown_due),
      style = bodyMedium,
      color = colors.textMuted,
    )
    else -> Text(
      countdownText(page.countdown),
      style = bodyMedium,
      color = colors.textMuted,
    )
  }
}

@Composable
private fun OverdueLine() {
  val colors = GlorianaTheme.colors
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
  ) {
    Icon(
      painterResource(Res.drawable.ic_error_20),
      contentDescription = null,
      modifier = Modifier.size(OverdueIconSize),
      tint = colors.dangerText,
    )
    Text(
      stringResource(Res.string.summary_countdown_overdue),
      style = GlorianaTheme.type.material.bodyMedium,
      color = colors.dangerText,
    )
  }
}

@Composable
private fun countdownText(countdown: SummaryCountdown): String {
  val remaining = countdown.messagesUntilCut.coerceAtLeast(1)
  return pluralStringResource(Res.plurals.summary_countdown_messages, remaining, remaining)
}

internal class FailureRetryAction(
  val label: String,
  val enabled: Boolean,
  val running: Boolean,
  val onClick: () -> Unit,
)

@Composable
internal fun SummaryFailureNote(
  failure: SummaryFailure,
  headlineBecause: StringResource,
  headlinePlain: StringResource,
  detail: StringResource,
  retry: FailureRetryAction,
  keptLogs: Set<Uuid>,
  onOpenLog: (Uuid) -> Unit,
  modifier: Modifier = Modifier,
) {
  NoteCard(modifier) {
    val reason = summaryFailureReason(failure)
    val headline = if (reason != null) {
      textWith(headlineBecause, reason)
    } else {
      AnnotatedString(stringResource(headlinePlain))
    }
    NoteLine(boldThenPlain(headline, stringResource(detail)))
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
      verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
    ) {
      GlorianaButton(
        retry.label,
        retry.onClick,
        kind = ButtonKind.Secondary,
        icon = Res.drawable.ic_refresh_20,
        enabled = retry.enabled,
        running = retry.running,
      )
      val logId = failure.logId?.takeIf { it in keptLogs }
      if (logId != null) {
        GlorianaButton(
          stringResource(Res.string.see_the_log),
          { onOpenLog(logId) },
          kind = ButtonKind.Ghost,
          icon = Res.drawable.ic_receipt_long,
        )
      }
    }
  }
}

@Composable
internal fun FailedSnippetWarning(
  failure: SummaryFailure,
  running: Boolean,
  keptLogs: Set<Uuid>,
  onTryNow: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenLog: (Uuid) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (failure == SummaryFailure.NoConnection) {
    NoteCard(modifier) {
      NoteLine(
        boldThenPlain(
          stringResource(Res.string.summary_warning_no_connection),
          stringResource(Res.string.summary_warning_no_connection_detail),
        ),
      )
      GlorianaButton(
        stringResource(Res.string.summary_open_settings),
        onOpenSettings,
        kind = ButtonKind.Secondary,
        icon = Res.drawable.ic_arrow_forward_20,
      )
    }
  } else {
    SummaryFailureNote(
      failure = failure,
      headlineBecause = Res.string.summary_warning_failed_because,
      headlinePlain = Res.string.summary_warning_failed,
      detail = Res.string.summary_warning_failed_detail,
      retry = FailureRetryAction(
        label = stringResource(if (running) Res.string.summary_trying else Res.string.summary_try_now),
        enabled = !running,
        running = running,
        onClick = onTryNow,
      ),
      keptLogs = keptLogs,
      onOpenLog = onOpenLog,
      modifier = modifier,
    )
  }
}

@Composable
internal fun PresetLeftOutWarning(
  warning: PresetLeftOut,
  onOpenPreset: (Uuid) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  InfoCard(Res.drawable.ic_warning, modifier) {
    val detail = pluralStringResource(
      Res.plurals.summary_warning_preset_left_out_detail,
      warning.snippetCount,
      slot(0).toString(),
      warning.snippetCount,
    )
    Text(
      boldThenPlain(stringResource(Res.string.summary_warning_preset_left_out, warning.presetName), null),
      style = GlorianaTheme.type.material.bodyMedium,
      color = colors.text,
    )
    Text(
      spliced(detail, listOf(code(SUMMARY_MACRO))),
      style = GlorianaTheme.type.material.bodyMedium,
      color = colors.textMuted,
    )
    GlorianaButton(
      stringResource(Res.string.summary_open_preset, warning.presetName),
      { onOpenPreset(warning.presetId) },
      kind = ButtonKind.Secondary,
      icon = Res.drawable.ic_arrow_forward_20,
    )
  }
}

@Composable
internal fun SummaryEmptyState(countdown: SummaryCountdown, snippetMessages: Int, modifier: Modifier = Modifier) {
  val text = if (countdown.cutDueByCount) {
    stringResource(Res.string.summary_empty_text_due, snippetMessages)
  } else {
    val remaining = countdown.messagesUntilCut.coerceAtLeast(1)
    pluralStringResource(Res.plurals.summary_empty_text, remaining, remaining, snippetMessages)
  }
  EmptyState(
    EmptyBlock(Res.drawable.ic_summarize_20, stringResource(Res.string.summary_empty_heading), text),
    modifier.fillMaxWidth().padding(top = GlorianaTheme.spacing.s24),
  )
}

@Composable
internal fun SummarySkeleton(modifier: Modifier = Modifier) {
  val spacing = GlorianaTheme.spacing
  Skeleton(modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s12)) {
      SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonStatusHeight), on = SkeletonSurface.Raised)
      SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonSnippetHeight), on = SkeletonSurface.Raised)
      SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonSnippetHeight), on = SkeletonSurface.Raised)
    }
  }
}
