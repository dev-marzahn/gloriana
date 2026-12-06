package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.code
import dev.marzahn.gloriana.ui.components.slot
import dev.marzahn.gloriana.ui.components.spliced
import dev.marzahn.gloriana.ui.components.textWith
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_receipt_long
import dev.marzahn.gloriana.ui.resources.ic_refresh_20
import dev.marzahn.gloriana.ui.resources.ic_warning
import dev.marzahn.gloriana.ui.resources.see_the_log
import dev.marzahn.gloriana.ui.resources.summary_hide_warning
import dev.marzahn.gloriana.ui.resources.summary_open_preset
import dev.marzahn.gloriana.ui.resources.summary_open_settings
import dev.marzahn.gloriana.ui.resources.summary_try_now
import dev.marzahn.gloriana.ui.resources.summary_trying
import dev.marzahn.gloriana.ui.resources.summary_warning_failed
import dev.marzahn.gloriana.ui.resources.summary_warning_failed_because
import dev.marzahn.gloriana.ui.resources.summary_warning_failed_detail
import dev.marzahn.gloriana.ui.resources.summary_warning_no_connection
import dev.marzahn.gloriana.ui.resources.summary_warning_no_connection_detail
import dev.marzahn.gloriana.ui.resources.summary_warning_preset_left_out
import dev.marzahn.gloriana.ui.resources.summary_warning_preset_left_out_detail
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private const val SUMMARY_MACRO = "{{summary}}"

class SummaryNoteActions(
  val onTryNow: () -> Unit,
  val onOpenSummarySettings: () -> Unit,
  val onOpenLog: (Uuid) -> Unit,
  val onOpenPreset: (Uuid) -> Unit,
  val onDismissFailure: () -> Unit,
  val onDismissPresetWarning: () -> Unit,
)

@Composable
internal fun SummaryWarnings(page: ChatPage, actions: SummaryNoteActions) {
  if (!page.canGoOn) return
  page.summary.shownFailure?.let { occurrence ->
    SummaryFailedNote(occurrence.failure, page.summary.writing, page.logs, actions)
  }
  page.summary.presetLeftOut?.let { warning ->
    PresetLeftOutNote(warning, actions)
  }
}

@Composable
private fun SummaryFailedNote(
  failure: SummaryFailure,
  writing: Boolean,
  logs: KeptLogs,
  actions: SummaryNoteActions,
) {
  if (failure == SummaryFailure.NoConnection) {
    NoteCard(onDismiss = actions.onDismissFailure, dismissLabel = Res.string.summary_hide_warning) {
      NoteLine(
        boldThenPlain(
          stringResource(Res.string.summary_warning_no_connection),
          stringResource(Res.string.summary_warning_no_connection_detail),
        ),
      )
      GlorianaButton(
        stringResource(Res.string.summary_open_settings),
        actions.onOpenSummarySettings,
        kind = ButtonKind.Secondary,
        icon = Res.drawable.ic_arrow_forward_20,
      )
    }
    return
  }
  val reason = summaryFailureReason(failure)
  val headline = if (reason != null) {
    textWith(Res.string.summary_warning_failed_because, reason)
  } else {
    AnnotatedString(stringResource(Res.string.summary_warning_failed))
  }
  val logId = failure.logId?.takeIf { logs.keeps(it) }
  NoteCard(onDismiss = actions.onDismissFailure, dismissLabel = Res.string.summary_hide_warning) {
    NoteLine(boldThenPlain(headline, stringResource(Res.string.summary_warning_failed_detail)))
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
      verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
    ) {
      GlorianaButton(
        stringResource(if (writing) Res.string.summary_trying else Res.string.summary_try_now),
        actions.onTryNow,
        kind = ButtonKind.Secondary,
        icon = Res.drawable.ic_refresh_20,
        enabled = !writing,
      )
      if (logId != null) {
        GlorianaButton(
          stringResource(Res.string.see_the_log),
          { actions.onOpenLog(logId) },
          kind = ButtonKind.Ghost,
          icon = Res.drawable.ic_receipt_long,
        )
      }
    }
  }
}

@Composable
private fun PresetLeftOutNote(warning: PresetLeftOutWarning, actions: SummaryNoteActions) {
  val headline = stringResource(Res.string.summary_warning_preset_left_out, warning.presetName)
  val detail = spliced(
    pluralStringResource(
      Res.plurals.summary_warning_preset_left_out_detail,
      warning.snippetCount,
      slot(0).toString(),
      warning.snippetCount,
    ),
    listOf(code(SUMMARY_MACRO)),
  )
  val combined = buildAnnotatedString {
    withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(headline) }
    append(" ")
    append(detail)
  }
  InfoCard(
    Res.drawable.ic_warning,
    onDismiss = actions.onDismissPresetWarning,
    dismissLabel = Res.string.summary_hide_warning,
  ) {
    Text(combined, style = GlorianaTheme.type.material.bodyMedium, color = GlorianaTheme.colors.textMuted)
    GlorianaButton(
      stringResource(Res.string.summary_open_preset, warning.presetName),
      { actions.onOpenPreset(warning.presetId) },
      kind = ButtonKind.Secondary,
      icon = Res.drawable.ic_arrow_forward_20,
    )
  }
}
