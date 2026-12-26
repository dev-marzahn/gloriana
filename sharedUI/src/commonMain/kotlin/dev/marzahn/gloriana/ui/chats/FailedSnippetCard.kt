package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.InfoLine
import dev.marzahn.gloriana.ui.components.InfoTone
import dev.marzahn.gloriana.ui.components.textWith
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.ic_receipt_long
import dev.marzahn.gloriana.ui.resources.ic_refresh_20
import dev.marzahn.gloriana.ui.resources.see_the_log
import dev.marzahn.gloriana.ui.resources.summary_hide_warning
import dev.marzahn.gloriana.ui.resources.summary_open_settings
import dev.marzahn.gloriana.ui.resources.summary_try_now
import dev.marzahn.gloriana.ui.resources.summary_trying
import dev.marzahn.gloriana.ui.resources.summary_warning_failed
import dev.marzahn.gloriana.ui.resources.summary_warning_failed_because
import dev.marzahn.gloriana.ui.resources.summary_warning_failed_detail
import dev.marzahn.gloriana.ui.resources.summary_warning_no_connection
import dev.marzahn.gloriana.ui.resources.summary_warning_no_connection_detail
import dev.marzahn.gloriana.ui.resources.summary_warning_stopped_detail
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

internal class FailedSnippetActions(
  val onTryNow: () -> Unit,
  val onOpenSettings: () -> Unit,
  val onOpenLog: (Uuid) -> Unit,
)

@Composable
internal fun FailedSnippetCard(
  failure: SummaryFailure,
  running: Boolean,
  keepsLog: (Uuid) -> Boolean,
  actions: FailedSnippetActions,
  modifier: Modifier = Modifier,
  onDismiss: (() -> Unit)? = null,
) {
  InfoCard(Res.drawable.ic_error, modifier, InfoTone.Failed, onDismiss, Res.string.summary_hide_warning) {
    when (failure) {
      SummaryFailure.NoConnection -> {
        InfoLine(
          AnnotatedString(stringResource(Res.string.summary_warning_no_connection)),
          AnnotatedString(stringResource(Res.string.summary_warning_no_connection_detail)),
        )
        OpenSummarySettingsButton(ButtonKind.Secondary, actions.onOpenSettings)
      }
      is SummaryFailure.CutOff -> {
        FailedSnippetLine(failure, Res.string.summary_warning_stopped_detail)
        FailureActions(tryNow(running, actions.onTryNow)) {
          OpenSummarySettingsButton(ButtonKind.Ghost, actions.onOpenSettings)
        }
      }
      else -> {
        FailedSnippetLine(failure, Res.string.summary_warning_failed_detail)
        FailureActions(tryNow(running, actions.onTryNow)) {
          SeeTheLogButton(failure, keepsLog, actions.onOpenLog)
        }
      }
    }
  }
}

@Composable
private fun FailedSnippetLine(failure: SummaryFailure, detail: StringResource) = InfoLine(
  failureHeadline(failure, Res.string.summary_warning_failed_because, Res.string.summary_warning_failed),
  AnnotatedString(stringResource(detail)),
)

@Composable
private fun tryNow(running: Boolean, onTryNow: () -> Unit) = FailureRetryAction(
  label = stringResource(if (running) Res.string.summary_trying else Res.string.summary_try_now),
  enabled = !running,
  running = running,
  onClick = onTryNow,
)

@Composable
private fun OpenSummarySettingsButton(kind: ButtonKind, onOpenSettings: () -> Unit) = GlorianaButton(
  stringResource(Res.string.summary_open_settings),
  onOpenSettings,
  kind = kind,
  icon = Res.drawable.ic_arrow_forward_20,
)

@Composable
internal fun failureHeadline(
  failure: SummaryFailure,
  headlineBecause: StringResource,
  headlinePlain: StringResource,
): AnnotatedString {
  val reason = summaryFailureReason(failure)
  return if (reason != null) textWith(headlineBecause, reason) else AnnotatedString(stringResource(headlinePlain))
}

internal class FailureRetryAction(
  val label: String,
  val enabled: Boolean,
  val running: Boolean,
  val onClick: () -> Unit,
)

@Composable
internal fun FailureActions(retry: FailureRetryAction, otherAction: @Composable () -> Unit) {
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
    otherAction()
  }
}

@Composable
internal fun SeeTheLogButton(failure: SummaryFailure, keepsLog: (Uuid) -> Boolean, onOpenLog: (Uuid) -> Unit) {
  val logId = failure.logId?.takeIf(keepsLog) ?: return
  GlorianaButton(
    stringResource(Res.string.see_the_log),
    { onOpenLog(logId) },
    kind = ButtonKind.Ghost,
    icon = Res.drawable.ic_receipt_long,
  )
}
