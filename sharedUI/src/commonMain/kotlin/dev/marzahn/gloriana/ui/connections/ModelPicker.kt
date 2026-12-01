package dev.marzahn.gloriana.ui.connections

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.connection.api.HostModel
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.components.NoteCard
import dev.marzahn.gloriana.ui.components.NoteLine
import dev.marzahn.gloriana.ui.components.Skeleton
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.components.SkeletonSurface
import dev.marzahn.gloriana.ui.components.boldThenPlain
import dev.marzahn.gloriana.ui.components.highlighted
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.components.textWith
import dev.marzahn.gloriana.ui.picker.PickerDialog
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerMatch
import dev.marzahn.gloriana.ui.picker.PickerCurrent
import dev.marzahn.gloriana.ui.picker.PickerOptions
import dev.marzahn.gloriana.ui.picker.PickerText
import dev.marzahn.gloriana.ui.picker.SearchablePickerList
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.asking_models
import dev.marzahn.gloriana.ui.resources.filter_models
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.resources.ic_refresh_20
import dev.marzahn.gloriana.ui.resources.model_list_failed
import dev.marzahn.gloriana.ui.resources.model_picker_all
import dev.marzahn.gloriana.ui.resources.no_model_matches
import dev.marzahn.gloriana.ui.resources.pick_model_count
import dev.marzahn.gloriana.ui.resources.pick_model_title
import dev.marzahn.gloriana.ui.resources.picker_picked
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val SKELETON_ROWS = 6
private val SkeletonLine = 14.dp
private val SkeletonWidth = 200.dp
private val RowHeight = 48.dp

@Composable
fun ModelPicker(
  host: String,
  list: ModelList,
  current: String,
  onPick: (HostModel) -> Unit,
  onRetry: () -> Unit,
  onDismiss: () -> Unit,
) {
  PickerDialog(onDismiss) { frame ->
    val subtitle = when (list) {
      ModelList.Asking -> stringResource(Res.string.asking_models, host)
      is ModelList.Listed ->
        pluralStringResource(Res.plurals.pick_model_count, list.models.size, host, list.models.size)
      is ModelList.Failed -> null
    }
    PickerHeader(stringResource(Res.string.pick_model_title), frame.exit, onDismiss, subtitle = subtitle)
    when (list) {
      ModelList.Asking -> Skeleton { ModelSkeletons(frame.surface) }
      is ModelList.Listed -> ListedModels(list.models, current, onPick)
      is ModelList.Failed -> ModelListFailed(list.refusal, onRetry)
    }
  }
}

internal fun modelOptions(models: List<HostModel>, current: String): PickerOptions<HostModel> {
  val currentId = current.trim()
  return PickerOptions(
    models,
    key = { it.id },
    name = { it.shownName },
    line = { it.id },
    current = PickerCurrent(Res.string.picker_picked) { it.id == currentId },
  )
}

private val HostModel.shownName: String? get() = name?.trim()?.takeIf { it.isNotEmpty() && it != id }

@Composable
private fun ColumnScope.ListedModels(models: List<HostModel>, current: String, onPick: (HostModel) -> Unit) {
  val text = PickerText(
    search = Res.plurals.filter_models,
    allHeading = Res.string.model_picker_all,
    noMatch = Res.string.no_model_matches,
  )
  SearchablePickerList(modelOptions(models, current), text) { match, isCurrent -> ModelRow(match, isCurrent, onPick) }
}

@Composable
private fun ModelRow(match: PickerMatch<HostModel>, current: Boolean, onPick: (HostModel) -> Unit) {
  val model = match.item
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
      val id = highlighted(model.id, match.inLine)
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
private fun ModelListFailed(refusal: Refusal.Shown, onRetry: () -> Unit) {
  NoteCard(Modifier.padding(horizontal = GlorianaTheme.spacing.s16)) {
    when (refusal) {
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

@Composable
private fun ModelSkeletons(surface: SkeletonSurface) {
  val spacing = GlorianaTheme.spacing
  Column(
    Modifier.padding(horizontal = spacing.s16, vertical = spacing.s12),
    verticalArrangement = Arrangement.spacedBy(spacing.s14),
  ) {
    repeat(SKELETON_ROWS) {
      SkeletonBlock(Modifier.width(SkeletonWidth).height(SkeletonLine), on = surface)
    }
  }
}
