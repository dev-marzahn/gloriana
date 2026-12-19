package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.disabledUnless

class SegmentCount(val shown: String, val spokenLabel: String)

@Composable
internal fun SegmentLabel(segment: Segment<*>, color: Color, enabled: Boolean) {
  val count = segment.count
  if (count == null) {
    Text(segment.label, style = GlorianaTheme.type.material.labelLarge, color = color, maxLines = 1)
    return
  }
  Row(
    Modifier.clearAndSetSemantics { contentDescription = count.spokenLabel },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s4),
  ) {
    Text(segment.label, style = GlorianaTheme.type.material.labelLarge, color = color, maxLines = 1)
    Text(
      count.shown,
      style = GlorianaTheme.type.material.labelMedium,
      color = GlorianaTheme.colors.textSubtle.disabledUnless(enabled),
      maxLines = 1,
    )
  }
}
