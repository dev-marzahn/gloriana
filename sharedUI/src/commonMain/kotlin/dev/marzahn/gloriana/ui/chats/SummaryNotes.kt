package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import dev.marzahn.gloriana.logic.summary.SummaryFailure
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.InfoCard
import dev.marzahn.gloriana.ui.components.InfoLine
import dev.marzahn.gloriana.ui.components.code
import dev.marzahn.gloriana.ui.components.slot
import dev.marzahn.gloriana.ui.components.spliced
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_arrow_forward_20
import dev.marzahn.gloriana.ui.resources.ic_warning
import dev.marzahn.gloriana.ui.resources.summary_hide_warning
import dev.marzahn.gloriana.ui.resources.summary_open_preset
import dev.marzahn.gloriana.ui.resources.summary_warning_preset_left_out
import dev.marzahn.gloriana.ui.resources.summary_warning_preset_left_out_detail
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val SUMMARY_MACRO = "{{summary}}"

internal sealed interface SummaryWarningItem {
  data class Failed(val failure: SummaryFailure) : SummaryWarningItem

  data class PresetLeftOut(val warning: PresetLeftOutWarning) : SummaryWarningItem
}

internal fun summaryWarnings(page: ChatPage): List<SummaryWarningItem> {
  if (!page.canGoOn) return emptyList()
  return buildList {
    page.summary.shownFailure?.let { add(SummaryWarningItem.Failed(it.failure)) }
    page.summary.presetLeftOut?.let { add(SummaryWarningItem.PresetLeftOut(it)) }
  }
}

@Composable
internal fun SummaryWarningCard(item: SummaryWarningItem, page: ChatPage, actions: ChatPageActions) {
  when (item) {
    is SummaryWarningItem.Failed -> FailedSnippetCard(
      failure = item.failure,
      running = page.summary.writing,
      keepsLog = page.logs::keeps,
      actions = FailedSnippetActions(
        onTryNow = { actions.on(ChatIntent.TrySummaryNow) },
        onOpenSettings = { actions.open(ChatTarget.SummarySettings) },
        onOpenLog = { actions.open(ChatTarget.Log(it)) },
      ),
      onDismiss = { actions.on(ChatIntent.DismissSummaryFailure) },
    )
    is SummaryWarningItem.PresetLeftOut -> PresetLeftOutNote(item.warning, actions)
  }
}

@Composable
internal fun PresetLeftOutLine(presetName: String, snippetCount: Int) {
  val detail = pluralStringResource(
    Res.plurals.summary_warning_preset_left_out_detail,
    snippetCount,
    slot(0).toString(),
    snippetCount,
  )
  InfoLine(
    AnnotatedString(stringResource(Res.string.summary_warning_preset_left_out, presetName)),
    spliced(detail, listOf(code(SUMMARY_MACRO))),
  )
}

@Composable
private fun PresetLeftOutNote(warning: PresetLeftOutWarning, actions: ChatPageActions) {
  InfoCard(
    Res.drawable.ic_warning,
    onDismiss = { actions.on(ChatIntent.DismissPresetSummaryWarning) },
    dismissLabel = Res.string.summary_hide_warning,
  ) {
    PresetLeftOutLine(warning.presetName, warning.snippetCount)
    GlorianaButton(
      stringResource(Res.string.summary_open_preset, warning.presetName),
      { actions.open(ChatTarget.PresetInLibrary(warning.presetId)) },
      kind = ButtonKind.Secondary,
      icon = Res.drawable.ic_arrow_forward_20,
    )
  }
}
