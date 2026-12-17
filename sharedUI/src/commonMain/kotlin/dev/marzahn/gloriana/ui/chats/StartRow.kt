package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val StartRowHeight = 64.dp
private val ChevronSize = 20.dp
private val LineTopGap = 2.dp
internal const val PICKER_LINE_MAX_LINES = 2
internal const val START_ROW_TILE_TAG = "start_row_tile"
internal const val START_ROW_CHEVRON_TAG = "start_row_chevron"

@Composable
internal fun StartRow(
  icon: DrawableResource,
  kind: String,
  value: String,
  line: String?,
  enabled: Boolean,
  onClick: () -> Unit,
  lineMaxLines: Int,
  showDefaultMark: Boolean,
  valueMuted: Boolean,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .tappable(GlorianaTheme.shapes.control, enabled = enabled, onClick = onClick)
      .heightIn(min = StartRowHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s12),
    verticalAlignment = Alignment.Top,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    RowTile(icon, ListDensity.Screen, Modifier.testTag(START_ROW_TILE_TAG))
    Column(Modifier.weight(1f)) {
      Text(kind, style = type.labelMedium, color = colors.textSubtle)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s6)) {
        Text(
          value,
          Modifier.weight(1f, fill = false),
          style = type.titleMedium,
          color = if (valueMuted) colors.textSubtle else colors.text,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        DefaultMark(showDefaultMark, growRowHeight = false)
      }
      if (!line.isNullOrBlank()) {
        Text(
          line,
          Modifier.fillMaxWidth().padding(top = LineTopGap),
          style = type.bodySmall,
          color = colors.textMuted,
          maxLines = lineMaxLines,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    Icon(
      painterResource(Res.drawable.ic_chevron_right),
      null,
      Modifier.padding(top = spacing.s10).size(ChevronSize).testTag(START_ROW_CHEVRON_TAG),
      tint = colors.textSubtle,
    )
  }
}
