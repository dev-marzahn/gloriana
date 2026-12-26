package dev.marzahn.gloriana.ui.summary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.summary.StaleCause
import dev.marzahn.gloriana.ui.chats.FailureRetryAction
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.Folding
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaTooltip
import dev.marzahn.gloriana.ui.components.LabelEdge
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.RunningLine
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.edit
import dev.marzahn.gloriana.ui.resources.ic_edit
import dev.marzahn.gloriana.ui.resources.ic_edit_20
import dev.marzahn.gloriana.ui.resources.ic_expand_less_20
import dev.marzahn.gloriana.ui.resources.ic_expand_more_20
import dev.marzahn.gloriana.ui.resources.ic_layers
import dev.marzahn.gloriana.ui.resources.ic_refresh_20
import dev.marzahn.gloriana.ui.resources.ic_update
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.summary_built_from
import dev.marzahn.gloriana.ui.resources.summary_hidden_left_out
import dev.marzahn.gloriana.ui.resources.summary_layer_count
import dev.marzahn.gloriana.ui.resources.summary_layer_heading
import dev.marzahn.gloriana.ui.resources.summary_range
import dev.marzahn.gloriana.ui.resources.summary_range_single
import dev.marzahn.gloriana.ui.resources.summary_regenerate
import dev.marzahn.gloriana.ui.resources.summary_regenerate_busy
import dev.marzahn.gloriana.ui.resources.summary_regenerate_failed
import dev.marzahn.gloriana.ui.resources.summary_regenerate_failed_because
import dev.marzahn.gloriana.ui.resources.summary_regenerate_failed_detail
import dev.marzahn.gloriana.ui.resources.summary_regenerating
import dev.marzahn.gloriana.ui.resources.summary_spoken_group
import dev.marzahn.gloriana.ui.resources.summary_spoken_group_no_range
import dev.marzahn.gloriana.ui.resources.summary_spoken_group_single
import dev.marzahn.gloriana.ui.resources.summary_stale_message
import dev.marzahn.gloriana.ui.resources.summary_stale_recalled
import dev.marzahn.gloriana.ui.resources.summary_stale_snippet
import dev.marzahn.gloriana.ui.resources.summary_tag_edited
import dev.marzahn.gloriana.ui.resources.summary_tag_stale
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.collapseOut
import dev.marzahn.gloriana.ui.theme.expandIn
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val LayerIconSize = 20.dp
private val TagIconSize = 14.dp
private val TagVerticalPadding = 2.dp
private val TagGap = 4.dp
private val StaleIconSize = 16.dp
private val SourceBorderWidth = 2.dp
private val FlushStartRingOverhang = 18.dp
private val SourceLineRingGap = 2.dp
private val NestedContentInset = FlushStartRingOverhang + SourceLineRingGap
private const val FOLD_LINES = 8

@Composable
internal fun LayerHeading(layer: Int, count: Int, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  Row(
    modifier.fillMaxWidth().padding(top = GlorianaTheme.spacing.s8),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
  ) {
    Icon(painterResource(Res.drawable.ic_layers), null, Modifier.size(LayerIconSize), tint = colors.textSubtle)
    Text(
      stringResource(Res.string.summary_layer_heading, layer),
      style = GlorianaTheme.type.material.titleLarge,
      color = colors.text,
    )
    Text(
      pluralStringResource(Res.plurals.summary_layer_count, count, count),
      style = GlorianaTheme.type.material.bodyMedium,
      color = colors.textMuted,
    )
  }
}

@Composable
internal fun SnippetCard(
  snippet: SummarySnippet,
  page: SummaryPage,
  actions: SummaryActions,
  modifier: Modifier = Modifier,
  nested: Boolean = false,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val panelColor = if (nested) colors.canvas else colors.raised
  val spokenHeader = spokenSnippetGroup(snippet)
  val cardModifier = modifier.semantics { contentDescription = spokenHeader }
  if (nested) {
    val borderColor = colors.border
    Column(
      cardModifier
        .fillMaxWidth()
        .padding(start = spacing.s16)
        .background(colors.canvas)
        .drawBehind {
          val stroke = SourceBorderWidth.toPx()
          drawLine(borderColor, Offset(stroke / 2f, 0f), Offset(stroke / 2f, size.height), strokeWidth = stroke)
        }
        .padding(start = SourceBorderWidth)
        .padding(horizontal = NestedContentInset, vertical = spacing.s10),
      verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
      SnippetCardBody(snippet, page, panelColor, actions)
    }
  } else {
    PanelFrame(cardModifier) {
      Column(
        Modifier.fillMaxWidth().padding(horizontal = spacing.s16, vertical = spacing.s14),
        verticalArrangement = Arrangement.spacedBy(spacing.s10),
      ) {
        SnippetCardBody(snippet, page, panelColor, actions)
      }
    }
  }
}

@Composable
private fun SnippetCardBody(
  snippet: SummarySnippet,
  page: SummaryPage,
  panelColor: Color,
  actions: SummaryActions,
) {
  val isRegenerating = page.regeneratingId == snippet.id
  val edit = page.edit?.takeIf { it.snippetId == snippet.id }
  val regenFailure = page.regenerationFailures[snippet.id]

  SnippetTopRow(snippet, isRegenerating)
  val staleCause = snippet.staleCause
  if (staleCause != null && !isRegenerating) StaleReasonLine(staleReason(staleCause, snippet.layer))
  if (edit != null) {
    SnippetEditor(edit, actions.onIntent)
  } else {
    val bodySize = GlorianaTheme.type.material.bodyMedium.fontSize
    val readingStyle = GlorianaTheme.type.reading.copy(fontSize = bodySize)
    Folding(lines = FOLD_LINES, panel = panelColor) {
      Crossfade(targetState = snippet.text, animationSpec = GlorianaTheme.motion.fade { default }) { shown ->
        Text(shown, style = readingStyle, color = GlorianaTheme.colors.text)
      }
    }
  }
  if (regenFailure != null) {
    SummaryFailureNote(
      failure = regenFailure,
      headlineBecause = Res.string.summary_regenerate_failed_because,
      headlinePlain = Res.string.summary_regenerate_failed,
      detail = Res.string.summary_regenerate_failed_detail,
      retry = FailureRetryAction(
        label = stringResource(Res.string.retry),
        enabled = !page.running,
        running = isRegenerating,
        onClick = { actions.onIntent(SummaryIntent.RequestRegenerate(snippet.id)) },
      ),
      keptLogs = page.keptLogs,
      onOpenLog = actions.onOpenLog,
    )
  }
  SnippetFoot(snippet, page, actions)
}

@Composable
private fun SnippetFoot(snippet: SummarySnippet, page: SummaryPage, actions: SummaryActions) {
  val showsSources = snippet.sources.isNotEmpty()
  val showsActions = !page.readOnly && page.edit?.snippetId != snippet.id
  if (showsSources || showsActions) {
    Column {
      if (showsSources) BuiltFromSection(snippet, page, actions)
      if (showsActions) {
        SnippetActions(
          snippet = snippet,
          isRegenerating = page.regeneratingId == snippet.id,
          anyRunning = page.running,
          onEdit = { actions.onIntent(SummaryIntent.StartEdit(snippet.id)) },
          onRegenerate = { actions.onIntent(SummaryIntent.RequestRegenerate(snippet.id)) },
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SnippetTopRow(snippet: SummarySnippet, isRegenerating: Boolean) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val rangeText = snippet.range?.let { range ->
    if (range.isSingle) {
      stringResource(Res.string.summary_range_single, range.first)
    } else {
      stringResource(Res.string.summary_range, range.first, range.last)
    }
  }
  FlowRow(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    verticalArrangement = Arrangement.spacedBy(spacing.s6),
    itemVerticalAlignment = Alignment.CenterVertically,
  ) {
    if (rangeText != null) {
      Text(rangeText, style = GlorianaTheme.type.material.labelMedium, color = colors.textSubtle)
    }
    if (snippet.hiddenCount > 0) {
      Text(
        stringResource(Res.string.summary_hidden_left_out, snippet.hiddenCount),
        style = GlorianaTheme.type.material.labelMedium,
        color = colors.textSubtle,
      )
    }
    if (isRegenerating) {
      RunningLine(stringResource(Res.string.summary_regenerating))
    } else {
      if (snippet.staleCause != null) SnippetTag(Res.drawable.ic_update, stringResource(Res.string.summary_tag_stale))
      if (snippet.edited) SnippetTag(Res.drawable.ic_edit, stringResource(Res.string.summary_tag_edited))
    }
  }
}

@Composable
private fun SnippetTag(icon: DrawableResource, label: String) {
  val colors = GlorianaTheme.colors
  Row(
    Modifier
      .background(colors.surface2, GlorianaTheme.shapes.pill)
      .padding(horizontal = GlorianaTheme.spacing.s8, vertical = TagVerticalPadding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(TagGap),
  ) {
    Icon(painterResource(icon), null, Modifier.size(TagIconSize), tint = colors.textMuted)
    Text(label, style = GlorianaTheme.type.material.labelSmall, color = colors.textMuted)
  }
}

private fun staleReason(cause: StaleCause, layer: Int): StringResource = when (cause) {
  StaleCause.Recalled -> Res.string.summary_stale_recalled
  StaleCause.Changed -> if (layer == 0) Res.string.summary_stale_message else Res.string.summary_stale_snippet
}

@Composable
private fun StaleReasonLine(textRes: StringResource) {
  val colors = GlorianaTheme.colors
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6),
  ) {
    Icon(painterResource(Res.drawable.ic_update), null, Modifier.size(StaleIconSize), tint = colors.textMuted)
    Text(stringResource(textRes), style = GlorianaTheme.type.material.bodySmall, color = colors.textMuted)
  }
}

@Composable
private fun BuiltFromSection(
  snippet: SummarySnippet,
  page: SummaryPage,
  actions: SummaryActions,
) {
  var expanded by rememberSaveable(snippet.id.toString()) { mutableStateOf(false) }
  val count = snippet.sources.size
  Column {
    GlorianaButton(
      pluralStringResource(Res.plurals.summary_built_from, count, count),
      { expanded = !expanded },
      kind = ButtonKind.Ghost,
      icon = if (expanded) Res.drawable.ic_expand_less_20 else Res.drawable.ic_expand_more_20,
      size = ButtonSize.XS,
      labelEdge = LabelEdge.FlushStart,
    )
    val motion = GlorianaTheme.motion
    AnimatedVisibility(expanded, enter = motion.expandIn(), exit = motion.collapseOut()) {
      Column(
        Modifier.padding(vertical = GlorianaTheme.spacing.s8),
        verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8),
      ) {
        snippet.sources.forEach { source -> SnippetCard(source, page, actions, nested = true) }
      }
    }
  }
}

@Composable
private fun SnippetActions(
  snippet: SummarySnippet,
  isRegenerating: Boolean,
  anyRunning: Boolean,
  onEdit: () -> Unit,
  onRegenerate: () -> Unit,
) {
  val regenKind = if (snippet.staleCause != null) ButtonKind.Secondary else ButtonKind.Ghost
  val busyElsewhere = anyRunning && !isRegenerating
  Row(horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s8)) {
    GlorianaButton(
      stringResource(Res.string.edit),
      onEdit,
      kind = ButtonKind.Ghost,
      icon = Res.drawable.ic_edit_20,
      enabled = !isRegenerating,
      labelEdge = LabelEdge.FlushStart,
    )
    if (busyElsewhere) {
      GlorianaTooltip(stringResource(Res.string.summary_regenerate_busy)) {
        GlorianaButton(
          stringResource(Res.string.summary_regenerate),
          onRegenerate,
          kind = regenKind,
          icon = Res.drawable.ic_refresh_20,
          enabled = false,
        )
      }
    } else {
      GlorianaButton(
        stringResource(Res.string.summary_regenerate),
        onRegenerate,
        kind = regenKind,
        icon = Res.drawable.ic_refresh_20,
        enabled = !anyRunning,
      )
    }
  }
}

@Composable
private fun spokenSnippetGroup(snippet: SummarySnippet): String {
  val range = snippet.range
  val base = when {
    range == null -> stringResource(Res.string.summary_spoken_group_no_range, snippet.layer)
    range.isSingle -> stringResource(Res.string.summary_spoken_group_single, snippet.layer, range.first)
    else -> stringResource(Res.string.summary_spoken_group, snippet.layer, range.first, range.last)
  }
  return listOfNotNull(
    base,
    stringResource(Res.string.summary_tag_stale).takeIf { snippet.staleCause != null },
    stringResource(Res.string.summary_tag_edited).takeIf { snippet.edited },
  ).joinToString(", ")
}
