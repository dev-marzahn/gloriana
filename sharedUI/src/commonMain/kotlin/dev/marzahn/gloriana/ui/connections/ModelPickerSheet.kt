package dev.marzahn.gloriana.ui.connections

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.connection.api.HostModel
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.GroupLabel
import dev.marzahn.gloriana.ui.components.NoSearchMatch
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.SearchField
import dev.marzahn.gloriana.ui.components.SheetButtons
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.components.SkeletonSurface
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.highlighted
import dev.marzahn.gloriana.ui.components.rangeOf
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.components.textWith
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.asking_models
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.filter_models
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_refresh_20
import dev.marzahn.gloriana.ui.resources.model_list_failed
import dev.marzahn.gloriana.ui.resources.no_model_matches
import dev.marzahn.gloriana.ui.resources.pick_model_count
import dev.marzahn.gloriana.ui.resources.pick_model_title
import dev.marzahn.gloriana.ui.resources.picker_count
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.SheetStyle
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val SKELETON_ROWS = 6
private val ListHeight = 360.dp
private val SkeletonLine = 14.dp
private val SkeletonWidth = 200.dp
private val RowHeight = 48.dp

@Composable
fun ModelPickerSheet(
  host: String,
  list: ModelList,
  current: String,
  onPick: (HostModel) -> Unit,
  onRetry: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val type = GlorianaTheme.type.material
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  var filter by rememberSaveable { mutableStateOf("") }
  GlorianaSheet(onDismiss, modifier) {
    Text(stringResource(Res.string.pick_model_title), style = type.headlineSmall, color = colors.text)
    val subtitle = when (list) {
      ModelList.Asking -> stringResource(Res.string.asking_models, host)
      is ModelList.Listed ->
        pluralStringResource(Res.plurals.pick_model_count, list.models.size, host, list.models.size)
      is ModelList.Failed -> null
    }
    subtitle?.let { Text(it, Modifier.padding(top = spacing.s8), style = type.bodyMedium, color = colors.textMuted) }
    Column(Modifier.padding(top = spacing.s16), verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      when (list) {
        ModelList.Asking -> Skeleton { ModelSkeletons() }
        is ModelList.Listed -> {
          val placeholder = pluralStringResource(Res.plurals.filter_models, list.models.size, list.models.size)
          SearchField(filter, { filter = it }, placeholder, Modifier.fillMaxWidth())
          ModelRows(list.models, filter, current, onPick, onClear = { filter = "" })
        }
        is ModelList.Failed -> NoteCard {
          when (val refusal = list.refusal) {
            is Refusal.Host -> NoteLine(
              boldThenPlain(
                textWith(Res.string.model_list_failed, refusal.failure.reason()),
                refusal.failure.details(StepFor.ModelList),
              ),
            )
            is Refusal.Keys -> NoteLine(refusal.note.text())
          }
          GlorianaButton(stringResource(Res.string.retry), onRetry, icon = Res.drawable.ic_refresh_20)
        }
      }
    }
    if (GlorianaTheme.widthClass.sheetStyle == SheetStyle.Dialog) {
      SheetButtons(Modifier.padding(top = spacing.s16)) { buttonModifier ->
        GlorianaButton(stringResource(Res.string.cancel), onDismiss, buttonModifier, kind = ButtonKind.Ghost)
      }
    }
  }
}

internal class ModelMatch(val model: HostModel, val inName: IntRange?, val inId: IntRange?)

internal fun List<HostModel>.shownFor(filter: String, current: String): List<ModelMatch> {
  val query = filter.trim()
  val chosen = current.trim()
  if (query.isEmpty()) return sortedByDescending { it.id == chosen }.map { ModelMatch(it, null, null) }
  return mapNotNull { model ->
    val inName = model.shownName?.rangeOf(query)
    val inId = model.id.rangeOf(query)
    if (inName == null && inId == null) null else ModelMatch(model, inName, inId)
  }
}

private val HostModel.shownName: String? get() = name?.trim()?.takeIf { it.isNotEmpty() && it != id }

@Composable
private fun ModelRows(
  models: List<HostModel>,
  filter: String,
  current: String,
  onPick: (HostModel) -> Unit,
  onClear: () -> Unit,
) {
  val query = filter.trim()
  val shown = models.shownFor(query, current)
  if (shown.isEmpty()) return NoSearchMatch(stringResource(Res.string.no_model_matches, query), onClear)
  if (query.isNotEmpty()) {
    GroupLabel(stringResource(Res.string.picker_count, shown.size, models.size), GlorianaTheme.spacing.s8)
  }
  LazyColumn(Modifier.fillMaxWidth().heightIn(max = ListHeight)) {
    items(shown, key = { it.model.id }) { match -> ModelRow(match, match.model.id == current.trim(), onPick) }
  }
}

@Composable
private fun ModelRow(match: ModelMatch, current: Boolean, onPick: (HostModel) -> Unit) {
  val model = match.model
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(shape) { onPick(model) }
      .semantics { selected = current }
      .background(if (current) colors.accentSoft else Color.Transparent, shape)
      .border(1.dp, if (current) colors.accentRing else Color.Transparent, shape)
      .heightIn(min = RowHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s6),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    Column(Modifier.weight(1f)) {
      val name = model.shownName
      val id = highlighted(model.id, match.inId)
      if (name == null) {
        Text(id, style = type.bodyLarge.copy(fontFamily = FontFamily.Monospace), color = colors.text)
      } else {
        Text(highlighted(name, match.inName), style = type.bodyLarge, color = colors.text)
        Text(id, style = type.bodySmall.copy(fontFamily = FontFamily.Monospace), color = colors.textSubtle)
      }
    }
    if (current) Icon(painterResource(Res.drawable.ic_check_20), null, tint = colors.accentText)
  }
}

@Composable
private fun ModelSkeletons() {
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s14)) {
    repeat(SKELETON_ROWS) {
      SkeletonBlock(Modifier.width(SkeletonWidth).height(SkeletonLine), on = SkeletonSurface.Raised)
    }
  }
}
