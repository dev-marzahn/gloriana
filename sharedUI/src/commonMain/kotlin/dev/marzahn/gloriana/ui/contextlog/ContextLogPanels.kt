package dev.marzahn.gloriana.ui.contextlog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import dev.marzahn.gloriana.logic.contextlog.ContextLog
import dev.marzahn.gloriana.logic.tokens.summed
import dev.marzahn.gloriana.ui.chats.failureCopy
import dev.marzahn.gloriana.ui.chats.restartCopy
import dev.marzahn.gloriana.ui.components.PanelRow
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.log_dropped_messages
import dev.marzahn.gloriana.ui.resources.log_dropped_nothing
import dev.marzahn.gloriana.ui.resources.log_dropped_to_fit
import dev.marzahn.gloriana.ui.resources.log_none
import dev.marzahn.gloriana.ui.resources.log_of_budget
import dev.marzahn.gloriana.ui.resources.log_result
import dev.marzahn.gloriana.ui.resources.log_result_failed
import dev.marzahn.gloriana.ui.resources.log_total_sent
import dev.marzahn.gloriana.ui.resources.log_used_lorebooks
import dev.marzahn.gloriana.ui.resources.log_used_preset
import dev.marzahn.gloriana.ui.resources.log_used_regex
import dev.marzahn.gloriana.ui.text.grouped
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

internal fun usedRows(log: ContextLog): List<PanelRow> = listOf<PanelRow>(
  { LabelledValue(stringResource(Res.string.log_used_preset)) { NamesOrNone(listOfNotNull(log.used.preset)) } },
  { LabelledValue(stringResource(Res.string.log_used_lorebooks)) { NamesOrNone(log.used.lorebooks) } },
  { LabelledValue(stringResource(Res.string.log_used_regex)) { NamesOrNone(log.used.regexScripts) } },
)

internal fun requestRows(page: LoggedPage): List<PanelRow> = listOfNotNull<PanelRow>(
  page.log.summary.failure?.let {
    { LabelledValue(stringResource(Res.string.log_result)) { FailedValue(page) } }
  },
  { LabelledValue(stringResource(Res.string.log_total_sent)) { TotalValue(page.log) } },
  { LabelledValue(stringResource(Res.string.log_dropped_to_fit)) { DroppedValue(page.log) } },
)

@Composable
private fun FailedValue(page: LoggedPage) {
  val colors = GlorianaTheme.colors
  val request = page.log.summary.kind.failedRequest
  val copy = when (val words = page.failureWords) {
    is LogFailureWords.Held -> failureCopy(words.failure, words.connection, words.hadText, request)
    is LogFailureWords.AfterRestart -> restartCopy(words.connection, hadText = false, request)
  }
  val failed = stringResource(Res.string.log_result_failed)
  val text = buildAnnotatedString {
    withStyle(SpanStyle(color = colors.dangerText)) { append(failed) }
    append(" ")
    append(copy.headline)
    copy.said?.let { append(" $it") }
    append(" ${copy.step}")
  }
  SelectionContainer {
    Text(text, style = GlorianaTheme.type.material.bodyLarge, color = colors.text)
  }
}

@Composable
private fun TotalValue(log: ContextLog) {
  val colors = GlorianaTheme.colors
  val total = marked(log.summary.total)
  val budget = pluralStringResource(Res.plurals.log_of_budget, log.budget, grouped(log.budget))
  val text = buildAnnotatedString {
    append(total)
    withStyle(SpanStyle(color = colors.textMuted)) { append(" $budget") }
  }
  Text(text, style = GlorianaTheme.type.material.bodyLarge, color = colors.text)
}

@Composable
private fun DroppedValue(log: ContextLog) {
  val dropped = log.dropped
  if (dropped.isEmpty()) {
    ValueText(stringResource(Res.string.log_dropped_nothing))
  } else {
    val count = tokens(dropped.map { it.count }.summed())
    ValueText(pluralStringResource(Res.plurals.log_dropped_messages, dropped.size, dropped.size, count))
  }
}

@Composable
private fun NamesOrNone(names: List<String>) {
  if (names.isEmpty()) {
    Text(
      stringResource(Res.string.log_none),
      style = GlorianaTheme.type.material.bodyLarge,
      color = GlorianaTheme.colors.textSubtle,
    )
  } else {
    ValueText(names.joinToString(", "))
  }
}

@Composable
private fun ValueText(text: String) {
  Text(text, style = GlorianaTheme.type.material.bodyLarge, color = GlorianaTheme.colors.text)
}

@Composable
private fun LabelledValue(label: String, value: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    Text(label, style = GlorianaTheme.type.material.labelMedium, color = GlorianaTheme.colors.textMuted)
    value()
  }
}
