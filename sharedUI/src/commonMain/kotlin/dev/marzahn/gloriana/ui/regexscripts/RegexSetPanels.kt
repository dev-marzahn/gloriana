package dev.marzahn.gloriana.ui.regexscripts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.ui.components.AddRow
import dev.marzahn.gloriana.ui.components.AddRowSize
import dev.marzahn.gloriana.ui.components.GlorianaSwitch
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.PanelHeading
import dev.marzahn.gloriana.ui.components.RowDivider
import dev.marzahn.gloriana.ui.components.fadeWhenDisabled
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.lists.ColumnRowPlaces
import dev.marzahn.gloriana.ui.lists.ReorderHandle
import dev.marzahn.gloriana.ui.lists.ReorderNews
import dev.marzahn.gloriana.ui.lists.RowLift
import dev.marzahn.gloriana.ui.lists.RowMoves
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lists.ScrollWhileDragging
import dev.marzahn.gloriana.ui.lists.Step
import dev.marzahn.gloriana.ui.lists.reorderHandleWidth
import dev.marzahn.gloriana.ui.lists.shown
import dev.marzahn.gloriana.ui.lists.stepped
import dev.marzahn.gloriana.ui.lists.trackRow
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_name
import dev.marzahn.gloriana.ui.resources.ic_drag_indicator
import dev.marzahn.gloriana.ui.resources.ic_error
import dev.marzahn.gloriana.ui.resources.ic_format_list_numbered
import dev.marzahn.gloriana.ui.resources.ic_tune
import dev.marzahn.gloriana.ui.resources.ic_upload_file_20
import dev.marzahn.gloriana.ui.resources.ic_warning
import dev.marzahn.gloriana.ui.resources.regex_add_from_json
import dev.marzahn.gloriana.ui.resources.regex_add_replacement
import dev.marzahn.gloriana.ui.resources.regex_find_cant_run
import dev.marzahn.gloriana.ui.resources.regex_line_with_timing
import dev.marzahn.gloriana.ui.resources.regex_moved_replacement
import dev.marzahn.gloriana.ui.resources.regex_replacement_new
import dev.marzahn.gloriana.ui.resources.regex_replacements_empty
import dev.marzahn.gloriana.ui.resources.regex_replacements_hint
import dev.marzahn.gloriana.ui.resources.regex_replacements_panel
import dev.marzahn.gloriana.ui.resources.regex_set_attached_to
import dev.marzahn.gloriana.ui.resources.regex_set_attached_to_hint
import dev.marzahn.gloriana.ui.resources.regex_set_attached_to_nothing
import dev.marzahn.gloriana.ui.resources.regex_set_chats_count
import dev.marzahn.gloriana.ui.resources.regex_set_no_name
import dev.marzahn.gloriana.ui.resources.regex_set_panel
import dev.marzahn.gloriana.ui.resources.regex_summaries_only_line
import dev.marzahn.gloriana.ui.text.movedToPlace
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlin.uuid.Uuid
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val HintIconSize = 16.dp
private val ErrorIconSize = 16.dp
private val WarningIconSize = 14.dp

private val replacementRowHeight: Dp
  @Composable @ReadOnlyComposable get() = if (GlorianaTheme.widthClass.pointerDense) 56.dp else 72.dp

class RegexSetEditing(
  val nameFocus: FocusRequester,
  val onIntent: (RegexSetIntent) -> Unit,
  val onOpenReplacement: (Uuid) -> Unit,
  val onAddReplacement: () -> Unit,
  val onAddFromJson: () -> Unit,
)

@Composable
internal fun RegexSetPanels(page: RegexSetPageState.Shown, editing: RegexSetEditing) {
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s24)) {
    SetInfoPanel(page, editing)
    ReplacementsPanel(page, editing)
  }
}

@Composable
private fun SetInfoPanel(page: RegexSetPageState.Shown, editing: RegexSetEditing) {
  val enabled = !page.session.isSaving
  val nameRow: @Composable () -> Unit = {
    val error = if (page.session.nameMissing) stringResource(Res.string.regex_set_no_name) else null
    LabelledField(stringResource(Res.string.field_name), error = error) {
      GlorianaTextField(
        page.draft.name,
        { editing.onIntent(RegexSetIntent.Edit(RegexSetEdit.SetName(it))) },
        Modifier.fillMaxWidth().focusRequester(editing.nameFocus),
        enabled = enabled,
        error = error,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
      )
    }
  }
  val attachedRow: @Composable () -> Unit = { AttachedToRow(page.chatCount) }
  Panel(
    Res.drawable.ic_tune,
    stringResource(Res.string.regex_set_panel),
    if (page.stored == null) listOf(nameRow) else listOf(nameRow, attachedRow),
  )
}

@Composable
private fun AttachedToRow(chatCount: Int) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  LabelledField(
    stringResource(Res.string.regex_set_attached_to),
    hint = AnnotatedString(stringResource(Res.string.regex_set_attached_to_hint)),
  ) {
    if (chatCount > 0) {
      Text(
        pluralStringResource(Res.plurals.regex_set_chats_count, chatCount, chatCount),
        style = type.bodyLarge,
        color = colors.text,
      )
    } else {
      Text(stringResource(Res.string.regex_set_attached_to_nothing), style = type.bodyLarge, color = colors.textSubtle)
    }
  }
}

private data class ScriptReorderState(
  val viewport: ScrollViewport,
  val places: ColumnRowPlaces<Uuid>,
  val rows: RowMoves<Uuid>,
  val news: ReorderNews?,
)

@Composable
private fun rememberScriptReorderState(
  scripts: List<RegexScript>,
  enabled: Boolean,
  onReorder: (List<Uuid>) -> Unit,
): ScriptReorderState {
  val scroll = rememberScrollState()
  val viewport = remember(scroll) { ScrollViewport(scroll) }
  val places = remember(viewport) { ColumnRowPlaces<Uuid>(viewport) }
  val scope = rememberCoroutineScope()
  val lift = remember(places, scope) { RowLift(places, scope) }
  val settleSpec = GlorianaTheme.motion.spatial.default.spec<Float>()
  val unnamed = stringResource(Res.string.regex_replacement_new)
  val byId = remember(scripts) { scripts.associateBy(RegexScript::id) }
  val arranged = remember(scripts) { scripts.map(RegexScript::id) }
  var news by remember { mutableStateOf<ReorderNews?>(null) }
  var newsSerial by remember { mutableIntStateOf(0) }
  val movedFormat = stringResource(Res.string.regex_moved_replacement)
  SideEffect(arranged) {
    places.keep(arranged)
    lift.arrangedChanged()
  }
  ScrollWhileDragging(lift)
  val rows = remember(arranged, byId, enabled, lift, settleSpec, unnamed, movedFormat) {
    object : RowMoves<Uuid> {
      override val lift: RowLift<Uuid> = lift
      override val arranged: List<Uuid> = arranged
      override val enabled: Boolean = enabled

      override fun name(key: Uuid): String = byId[key]?.scriptName?.trim().orEmpty().ifEmpty { unnamed }

      override fun move(key: Uuid, step: Step) {
        val next = arranged.stepped(key, step) ?: return
        onReorder(next)
        news = ReorderNews(movedToPlace(movedFormat, name(key), next.indexOf(key) + 1, next.size), ++newsSerial)
      }

      override fun drop() {
        lift.drop(settleSpec)?.let { dropped ->
          onReorder(dropped.order)
          val place = dropped.order.indexOf(dropped.key) + 1
          news = ReorderNews(movedToPlace(movedFormat, name(dropped.key), place, dropped.order.size), ++newsSerial)
        }
      }
    }
  }
  return ScriptReorderState(viewport, places, rows, news)
}

@Composable
private fun ReplacementsPanel(page: RegexSetPageState.Shown, editing: RegexSetEditing) {
  val spacing = GlorianaTheme.spacing
  val scripts = page.draft.scripts
  val enabled = !page.session.isSaving
  val byId = remember(scripts) { scripts.associateBy(RegexScript::id) }
  val reorder = rememberScriptReorderState(scripts, enabled) { orderedIds ->
    editing.onIntent(RegexSetIntent.Edit(RegexSetEdit.ReorderScripts(orderedIds)))
  }
  val lift = reorder.rows.lift
  val shownScripts = reorder.rows.shown.mapNotNull(byId::get)
  Column(reorder.viewport.modifier, verticalArrangement = Arrangement.spacedBy(spacing.s12)) {
    PanelHeading(Res.drawable.ic_format_list_numbered, stringResource(Res.string.regex_replacements_panel))
    reorder.news?.let { current ->
      Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = current.text })
    }
    PanelFrame {
      if (shownScripts.isEmpty()) {
        EmptyReplacementsNotice()
      } else {
        ReplacementsOrderHint()
        RowDivider()
        shownScripts.forEachIndexed { index, script ->
          key(script.id) {
            if (index > 0) RowDivider()
            val lifted = lift.lifted == script.id || lift.settling == script.id
            ReplacementRow(
              script = script,
              invalidFind = script.id in page.invalidScriptIds,
              enabled = enabled,
              rows = reorder.rows,
              onOpen = { editing.onOpenReplacement(script.id) },
              onToggle = { on -> editing.onIntent(RegexSetIntent.Edit(RegexSetEdit.SetScriptOn(script.id, on))) },
              modifier = Modifier.trackRow(reorder.places, script.id)
                .zIndex(if (lifted) 1f else 0f)
                .graphicsLayer { translationY = lift.translation(script.id) },
            )
          }
        }
      }
      RowDivider()
      AddRow(
        stringResource(Res.string.regex_add_replacement),
        editing.onAddReplacement,
        AddRowSize.S,
        Modifier.padding(horizontal = spacing.s8, vertical = spacing.s6),
        enabled = enabled,
      )
      RowDivider()
      AddRow(
        stringResource(Res.string.regex_add_from_json),
        editing.onAddFromJson,
        AddRowSize.S,
        Modifier.padding(horizontal = spacing.s8, vertical = spacing.s6),
        enabled = enabled,
        icon = Res.drawable.ic_upload_file_20,
      )
    }
  }
}

@Composable
private fun EmptyReplacementsNotice() {
  Text(
    stringResource(Res.string.regex_replacements_empty),
    Modifier.padding(horizontal = GlorianaTheme.spacing.s16, vertical = GlorianaTheme.spacing.s14),
    style = GlorianaTheme.type.material.bodySmall,
    color = GlorianaTheme.colors.textSubtle,
  )
}

@Composable
private fun ReplacementsOrderHint() {
  val spacing = GlorianaTheme.spacing
  Row(
    Modifier.padding(horizontal = spacing.s16, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
  ) {
    Icon(
      painterResource(Res.drawable.ic_drag_indicator),
      contentDescription = null,
      modifier = Modifier.size(HintIconSize),
      tint = GlorianaTheme.colors.textSubtle,
    )
    Text(
      stringResource(Res.string.regex_replacements_hint),
      style = GlorianaTheme.type.material.bodySmall,
      color = GlorianaTheme.colors.textSubtle,
    )
  }
}

@Composable
private fun ReplacementRow(
  script: RegexScript,
  invalidFind: Boolean,
  enabled: Boolean,
  rows: RowMoves<Uuid>,
  onOpen: () -> Unit,
  onToggle: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val name = script.scriptName.trim().ifEmpty { stringResource(Res.string.regex_replacement_new) }
  val on = !script.disabled
  val nameColor = if (on) colors.text else colors.textSubtle
  val lineColor = if (on) colors.textMuted else colors.textSubtle
  Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
    ReorderHandle(rows, script.id, Modifier.zIndex(1f))
    Row(
      Modifier
        .fillMaxWidth()
        .heightIn(min = replacementRowHeight)
        .tappable(GlorianaTheme.shapes.panelRow, enabled = enabled, onClick = onOpen)
        .padding(start = reorderHandleWidth + spacing.s6, end = spacing.s12, top = spacing.s6, bottom = spacing.s6),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
      Column(
        Modifier.weight(1f).fadeWhenDisabled(enabled).padding(vertical = spacing.s6),
        verticalArrangement = Arrangement.spacedBy(spacing.s6),
      ) {
        Text(
          name,
          style = type.titleMedium,
          color = nameColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        ReplacementSubtitle(script, invalidFind, lineColor)
      }
      GlorianaSwitch(checked = on, onCheckedChange = onToggle, enabled = enabled, label = name)
    }
  }
}

@Composable
private fun ReplacementSubtitle(script: RegexScript, invalidFind: Boolean, lineColor: Color) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  when {
    invalidFind -> Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
      Icon(painterResource(Res.drawable.ic_error), null, Modifier.size(ErrorIconSize), tint = colors.dangerText)
      Text(
        stringResource(Res.string.regex_find_cant_run),
        style = type.bodyMedium,
        color = colors.dangerText,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    script.summarisationOnly -> Text(
      stringResource(Res.string.regex_summaries_only_line),
      style = type.bodyMedium,
      color = lineColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    else -> {
      val placements = placementNames(script.placement).joinToString(", ")
      val timingLabel = stringResource(script.timing.label)
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
      ) {
        if (script.timing.isPermanent) {
          Icon(painterResource(Res.drawable.ic_warning), null, Modifier.size(WarningIconSize), tint = lineColor)
        }
        val text = if (placements.isEmpty()) {
          timingLabel
        } else {
          stringResource(Res.string.regex_line_with_timing, placements, timingLabel)
        }
        Text(text, style = type.bodyMedium, color = lineColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
internal fun placementNames(codes: List<Int>): List<String> = RegexPlacementOrder
  .filter { it.code in codes }
  .map { stringResource(it.label) }
