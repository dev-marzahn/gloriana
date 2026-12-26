package dev.marzahn.gloriana.ui.summary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.ui.chats.FailureActions
import dev.marzahn.gloriana.ui.chats.FailureRetryAction
import dev.marzahn.gloriana.ui.chats.PresetLeftOutLine
import dev.marzahn.gloriana.ui.chats.SeeTheLogButton
import dev.marzahn.gloriana.ui.chats.SummaryCountdownState
import dev.marzahn.gloriana.ui.chats.countdownLine
import dev.marzahn.gloriana.ui.chats.failureHeadline
import dev.marzahn.gloriana.ui.chats.stateWhen
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.EmptyState
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.LabelEdge
import dev.marzahn.gloriana.ui.components.MutedLine
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.components.SkeletonSurface
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.centredOnFirstLineOf
import dev.marzahn.gloriana.ui.components.drawnLineHeightOf
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_error_20
import dev.marzahn.gloriana.ui.resources.ic_summarize_20
import dev.marzahn.gloriana.ui.resources.ic_tune_20
import dev.marzahn.gloriana.ui.resources.ic_warning
import dev.marzahn.gloriana.ui.resources.summary_chat_read_only
import dev.marzahn.gloriana.ui.resources.summary_empty_heading
import dev.marzahn.gloriana.ui.resources.summary_empty_text
import dev.marzahn.gloriana.ui.resources.summary_empty_text_due
import dev.marzahn.gloriana.ui.resources.summary_empty_text_stopped
import dev.marzahn.gloriana.ui.resources.summary_open_preset
import dev.marzahn.gloriana.ui.resources.summary_status_overdue
import dev.marzahn.gloriana.ui.resources.summary_verbatim_count
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val StatusIconSize = 20.dp
private val FailedStatusIconSize = 14.dp
private val SkeletonSnippetHeight = 148.dp

@Composable
internal fun SummaryStatusPanel(
  page: SummaryPage,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  PanelFrame(modifier) {
    Row(
      Modifier.fillMaxWidth().padding(horizontal = spacing.s16, vertical = spacing.s14),
      horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
      val firstLine = GlorianaTheme.type.material.bodyLarge
      Icon(
        painterResource(Res.drawable.ic_summarize_20),
        contentDescription = null,
        modifier = Modifier.centredOnFirstLineOf(firstLine).size(StatusIconSize),
        tint = colors.textMuted,
      )
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.s10)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
          val count = page.countdown.countedMessages
          Text(
            pluralStringResource(Res.plurals.summary_verbatim_count, count, count),
            style = firstLine,
            color = colors.text,
          )
          StatusSubtitle(page)
        }
        GlorianaButton(
          stringResource(Res.string.destination_settings),
          onOpenSettings,
          kind = ButtonKind.Ghost,
          icon = Res.drawable.ic_tune_20,
          labelEdge = LabelEdge.FlushStart,
        )
      }
    }
  }
}

@Composable
internal fun SummaryStatusSkeleton(modifier: Modifier = Modifier) {
  val settingsButton = GlorianaTheme.widthClass.targetBox(ButtonSize.Regular.minHeight)
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val texts = drawnLineHeightOf(type.bodyLarge) + spacing.s6 + drawnLineHeightOf(type.bodyMedium)
  val panelHeight = spacing.s14 + texts + spacing.s10 + settingsButton + spacing.s14
  SkeletonBlock(modifier.fillMaxWidth().height(panelHeight), on = SkeletonSurface.Raised)
}

@Composable
private fun StatusSubtitle(page: SummaryPage) {
  if (page.readOnly) {
    MutedLine(stringResource(Res.string.summary_chat_read_only))
    return
  }
  when (val countdown = page.countdown.stateWhen(running = page.running, failure = page.chatFailure)) {
    SummaryCountdownState.Writing -> RunningLine(countdownLine(countdown))
    SummaryCountdownState.Overdue -> FailedStatusLine(stringResource(Res.string.summary_status_overdue))
    SummaryCountdownState.Stopped -> FailedStatusLine(countdownLine(countdown))
    SummaryCountdownState.Due, is SummaryCountdownState.Counting -> MutedLine(countdownLine(countdown))
  }
}

@Composable
private fun FailedStatusLine(text: String) {
  val colors = GlorianaTheme.colors
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
  ) {
    Icon(
      painterResource(Res.drawable.ic_error_20),
      contentDescription = null,
      modifier = Modifier.size(FailedStatusIconSize),
      tint = colors.dangerText,
    )
    Text(text, style = GlorianaTheme.type.material.bodyMedium, color = colors.dangerText)
  }
}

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
    NoteLine(boldThenPlain(failureHeadline(failure, headlineBecause, headlinePlain), stringResource(detail)))
    FailureActions(retry) { SeeTheLogButton(failure, keptLogs::contains, onOpenLog) }
  }
}

@Composable
internal fun PresetLeftOutWarning(
  warning: PresetLeftOut,
  onOpenPreset: (Uuid) -> Unit,
  modifier: Modifier = Modifier,
) {
  InfoCard(Res.drawable.ic_warning, modifier) {
    PresetLeftOutLine(warning.presetName, warning.snippetCount)
    GlorianaButton(
      stringResource(Res.string.summary_open_preset, warning.presetName),
      { onOpenPreset(warning.presetId) },
      kind = ButtonKind.Secondary,
      icon = Res.drawable.ic_arrow_forward_20,
    )
  }
}

@Composable
internal fun SummaryEmptyState(page: SummaryPage, modifier: Modifier = Modifier) {
  val remaining = page.countdown.messagesUntilCut
  val text = when {
    page.chatFailure is SummaryFailure.CutOff -> stringResource(Res.string.summary_empty_text_stopped)
    page.countdown.cutDue -> stringResource(Res.string.summary_empty_text_due, page.snippetMessages)
    else -> pluralStringResource(Res.plurals.summary_empty_text, remaining, remaining, page.snippetMessages)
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
      SummaryStatusSkeleton()
      SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonSnippetHeight), on = SkeletonSurface.Raised)
      SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonSnippetHeight), on = SkeletonSurface.Raised)
    }
  }
}
