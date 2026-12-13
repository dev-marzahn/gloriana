package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.janitor.JanitorResult
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.janitor_result_by
import dev.marzahn.gloriana.ui.resources.janitor_result_description
import dev.marzahn.gloriana.ui.resources.janitor_result_description_no_tags
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.stringResource

private val PhoneThumbWidth = 54.dp
private val PhoneThumbHeight = 72.dp
private val ExpandedThumbWidth = 42.dp
private val ExpandedThumbHeight = 56.dp
private val SubtleGap = 2.dp
private val RowTextGap = 4.dp
private const val SKELETON_TITLE_FRACTION = 0.7f
private const val SKELETON_SUBTITLE_FRACTION = 0.45f

@Composable
internal fun JanitorResultRow(
  result: JanitorResult,
  onWorkbench: Boolean,
  fetchAvatar: suspend (String) -> ByteArray?,
  onClick: () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  val thumbWidth = if (onWorkbench) ExpandedThumbWidth else PhoneThumbWidth
  val thumbHeight = if (onWorkbench) ExpandedThumbHeight else PhoneThumbHeight
  val spoken = if (result.tags.isEmpty()) {
    stringResource(Res.string.janitor_result_description_no_tags, result.name, result.creatorName)
  } else {
    stringResource(
      Res.string.janitor_result_description,
      result.name,
      result.creatorName,
      result.tags.joinToString(", "),
    )
  }
  Row(
    Modifier
      .fillMaxWidth()
      .background(colors.raised, shape)
      .border(1.dp, colors.border, shape)
      .semantics(mergeDescendants = true) { contentDescription = spoken }
      .tappable(shape, onClick = onClick)
      .padding(spacing.s10),
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    verticalAlignment = Alignment.Top,
  ) {
    JanitorPicture(
      cardId = result.id,
      name = result.name,
      avatarUrl = result.avatarUrl,
      fetchAvatar = fetchAvatar,
      modifier = Modifier.size(thumbWidth, thumbHeight).clip(shape),
    )
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RowTextGap)) {
      Text(
        result.name,
        style = type.titleMedium,
        color = colors.text,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (result.creatorName.isNotBlank()) {
        Text(
          stringResource(Res.string.janitor_result_by, result.creatorName),
          style = type.bodyMedium,
          color = colors.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      JanitorSingleLineTags(result.tags, Modifier.fillMaxWidth().padding(top = SubtleGap))
    }
  }
}

@Composable
internal fun JanitorResultSkeleton(onWorkbench: Boolean) {
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  val thumbWidth = if (onWorkbench) ExpandedThumbWidth else PhoneThumbWidth
  val thumbHeight = if (onWorkbench) ExpandedThumbHeight else PhoneThumbHeight
  Row(
    Modifier
      .fillMaxWidth()
      .background(GlorianaTheme.colors.raised, shape)
      .border(1.dp, GlorianaTheme.colors.border, shape)
      .padding(spacing.s10),
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    verticalAlignment = Alignment.Top,
  ) {
    SkeletonBlock(Modifier.size(thumbWidth, thumbHeight))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
      SkeletonBlock(Modifier.fillMaxWidth(SKELETON_TITLE_FRACTION).height(16.dp))
      SkeletonBlock(Modifier.fillMaxWidth(SKELETON_SUBTITLE_FRACTION).height(14.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(spacing.s6)) {
        SkeletonBlock(Modifier.width(56.dp).height(18.dp))
        SkeletonBlock(Modifier.width(48.dp).height(18.dp))
      }
    }
  }
}
