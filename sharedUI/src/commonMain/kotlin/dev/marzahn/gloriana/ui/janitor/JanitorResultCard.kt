package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.janitor.JanitorResult
import dev.marzahn.gloriana.ui.characters.fields.parseFieldMarkup
import dev.marzahn.gloriana.ui.characters.fields.plainText
import dev.marzahn.gloriana.ui.components.SkeletonBlock
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.janitor_result_by
import dev.marzahn.gloriana.ui.resources.janitor_result_spoken_header
import dev.marzahn.gloriana.ui.resources.janitor_result_spoken_header_no_creator
import dev.marzahn.gloriana.ui.resources.janitor_result_spoken_tags
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import dev.marzahn.gloriana.ui.theme.lookShadow
import org.jetbrains.compose.resources.stringResource

private val JanitorMinColumnWidth = 176.dp
private const val JANITOR_COMPACT_COLUMNS = 2
private const val CARD_PICTURE_RATIO = 4f / 5f
private const val NAME_LINES = 2
private const val DESCRIPTION_LINES = 4
private const val SKELETON_NAME_SECOND_FRACTION = 0.65f
private const val SKELETON_CREATOR_FRACTION = 0.45f
private const val SKELETON_DESC_SECOND_FRACTION = 0.92f
private const val SKELETON_DESC_THIRD_FRACTION = 0.72f
private val SkeletonNameHeight = 14.dp
private val SkeletonBodyHeight = 12.dp
private val SkeletonTagHeight = 20.dp
private val SkeletonTagFirstWidth = 56.dp
private val SkeletonTagSecondWidth = 48.dp

internal fun janitorGridColumns(widthClass: WidthClass, availableWidth: Dp, gap: Dp): Int =
  if (widthClass == WidthClass.Compact) {
    JANITOR_COMPACT_COLUMNS
  } else {
    ((availableWidth + gap) / (JanitorMinColumnWidth + gap)).toInt().coerceAtLeast(1)
  }

internal fun janitorResultPictureTag(cardId: String): String = "janitor-result-picture-$cardId"

@Composable
internal fun JanitorResultCard(
  result: JanitorResult,
  fetchAvatar: suspend (String) -> ByteArray?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  val plainDescription = remember(result.description) {
    if (result.description.isBlank()) "" else parseFieldMarkup(result.description).plainText()
  }
  val spoken = spokenCardDescription(result.name, result.creatorName, plainDescription, result.tags)

  Column(
    modifier
      .fillMaxWidth()
      .lookShadow(GlorianaTheme.shadows.soft, shape)
      .clip(shape)
      .background(colors.raised, shape)
      .border(1.dp, colors.border, shape)
      .semantics(mergeDescendants = true) { contentDescription = spoken }
      .tappable(shape, onClick = onClick),
  ) {
    Text(
      result.name,
      Modifier
        .fillMaxWidth()
        .padding(start = spacing.s10, top = spacing.s10, end = spacing.s10, bottom = spacing.s8),
      style = type.titleSmall,
      color = colors.text,
      minLines = NAME_LINES,
      maxLines = NAME_LINES,
      overflow = TextOverflow.Ellipsis,
    )
    JanitorPicture(
      cardId = result.id,
      name = result.name,
      avatarUrl = result.avatarUrl,
      fetchAvatar = fetchAvatar,
      modifier = Modifier
        .fillMaxWidth()
        .aspectRatio(CARD_PICTURE_RATIO)
        .testTag(janitorResultPictureTag(result.id)),
    )
    JanitorResultCardBody(result.creatorName, plainDescription, result.tags)
  }
}

@Composable
private fun JanitorResultCardBody(creatorName: String, plainDescription: String, tags: List<String>) {
  val colors = GlorianaTheme.colors
  val type = GlorianaTheme.type.material
  val spacing = GlorianaTheme.spacing
  Column(
    Modifier
      .fillMaxWidth()
      .padding(start = spacing.s10, top = spacing.s10, end = spacing.s10, bottom = spacing.s12),
  ) {
    val creatorText = if (creatorName.isNotBlank()) stringResource(Res.string.janitor_result_by, creatorName) else ""
    Text(
      creatorText,
      Modifier.fillMaxWidth(),
      style = type.bodySmall,
      color = colors.textSubtle,
      minLines = 1,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(spacing.s6))
    Text(
      plainDescription,
      Modifier.fillMaxWidth(),
      style = type.bodySmall,
      color = colors.textMuted,
      minLines = DESCRIPTION_LINES,
      maxLines = DESCRIPTION_LINES,
      overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(spacing.s10))
    JanitorTwoRowTags(tags, Modifier.fillMaxWidth())
  }
}

@Composable
internal fun JanitorSkeletonRows(rows: Int, columns: Int) {
  val gap = GlorianaTheme.spacing.s12
  Column(verticalArrangement = Arrangement.spacedBy(gap)) {
    repeat(rows) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        repeat(columns) { JanitorResultSkeleton(Modifier.weight(1f)) }
      }
    }
  }
}

@Composable
internal fun JanitorResultSkeleton(modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val shape = GlorianaTheme.shapes.control
  Column(
    modifier
      .fillMaxWidth()
      .clip(shape)
      .background(colors.raised, shape)
      .border(1.dp, colors.border, shape),
  ) {
    Column(
      Modifier
        .fillMaxWidth()
        .padding(start = spacing.s10, top = spacing.s10, end = spacing.s10, bottom = spacing.s8),
      verticalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
      SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonNameHeight))
      SkeletonBlock(Modifier.fillMaxWidth(SKELETON_NAME_SECOND_FRACTION).height(SkeletonNameHeight))
    }
    Box(Modifier.fillMaxWidth().aspectRatio(CARD_PICTURE_RATIO).background(colors.surface2))
    Column(
      Modifier
        .fillMaxWidth()
        .padding(start = spacing.s10, top = spacing.s10, end = spacing.s10, bottom = spacing.s12),
    ) {
      SkeletonBlock(Modifier.fillMaxWidth(SKELETON_CREATOR_FRACTION).height(SkeletonBodyHeight))
      Spacer(Modifier.height(spacing.s6))
      Column(verticalArrangement = Arrangement.spacedBy(spacing.s6)) {
        SkeletonBlock(Modifier.fillMaxWidth().height(SkeletonBodyHeight))
        SkeletonBlock(Modifier.fillMaxWidth(SKELETON_DESC_SECOND_FRACTION).height(SkeletonBodyHeight))
        SkeletonBlock(Modifier.fillMaxWidth(SKELETON_DESC_THIRD_FRACTION).height(SkeletonBodyHeight))
      }
      Spacer(Modifier.height(spacing.s10))
      Row(horizontalArrangement = Arrangement.spacedBy(spacing.s6)) {
        SkeletonBlock(Modifier.width(SkeletonTagFirstWidth).height(SkeletonTagHeight))
        SkeletonBlock(Modifier.width(SkeletonTagSecondWidth).height(SkeletonTagHeight))
      }
    }
  }
}

@Composable
private fun spokenCardDescription(
  name: String,
  creatorName: String,
  plainDescription: String,
  tags: List<String>,
): String {
  val header = if (creatorName.isNotBlank()) {
    stringResource(Res.string.janitor_result_spoken_header, name, creatorName)
  } else {
    stringResource(Res.string.janitor_result_spoken_header_no_creator, name)
  }
  val tagsPart = if (tags.isNotEmpty()) {
    stringResource(Res.string.janitor_result_spoken_tags, tags.joinToString(", "))
  } else {
    null
  }
  return listOfNotNull(header, plainDescription.takeIf { it.isNotEmpty() }, tagsPart).joinToString(" ")
}
