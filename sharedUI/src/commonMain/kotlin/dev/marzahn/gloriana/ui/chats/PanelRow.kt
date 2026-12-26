package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.EditPencil
import dev.marzahn.gloriana.ui.components.IconButtonKind
import dev.marzahn.gloriana.ui.components.centredOnFirstLineOf
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_chevron_right
import dev.marzahn.gloriana.ui.theme.DISABLED_ALPHA
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val RowIconSize = 20.dp
private val ChevronSize = 20.dp
private val RowMinHeight = 52.dp
private val ValueRowMinHeight = 64.dp
private const val VALUE_MAX_LINES = 2

internal enum class RowTone { Normal, Danger }

internal sealed interface RowEnd {
  data object Bare : RowEnd

  data object Chevron : RowEnd

  class PencilAndChevron(val edits: String, val onEdit: () -> Unit) : RowEnd
}

@Composable
internal fun PanelRow(
  icon: DrawableResource,
  label: String,
  value: String?,
  onClick: () -> Unit,
  enabled: Boolean = true,
  end: RowEnd = RowEnd.Chevron,
  tone: RowTone = RowTone.Normal,
  valueMaxLines: Int = VALUE_MAX_LINES,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val alpha = if (enabled) 1f else DISABLED_ALPHA
  val tint = when (tone) {
    RowTone.Normal -> colors.text
    RowTone.Danger -> colors.dangerText
  }
  val iconTint = when (tone) {
    RowTone.Normal -> colors.textMuted
    RowTone.Danger -> colors.dangerText
  }
  val hasValue = !value.isNullOrEmpty()
  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = if (hasValue) ValueRowMinHeight else RowMinHeight)
      .tappable(GlorianaTheme.shapes.control, enabled = enabled, onClick = onClick)
      .padding(horizontal = spacing.s16),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(painterResource(icon), null, Modifier.size(RowIconSize), tint = iconTint.copy(alpha = alpha))
    Spacer(Modifier.width(spacing.s12))
    Column(Modifier.weight(1f).padding(vertical = spacing.s10)) {
      Row(horizontalArrangement = Arrangement.spacedBy(spacing.s12)) {
        val labelStyle = GlorianaTheme.type.material.bodyLarge
        Text(label, Modifier.weight(1f), style = labelStyle, color = tint.copy(alpha = alpha))
        if (end == RowEnd.Chevron) RowChevron(Modifier.centredOnFirstLineOf(labelStyle))
      }
      if (hasValue) {
        Text(
          value,
          Modifier.fillMaxWidth(),
          style = GlorianaTheme.type.material.bodyMedium,
          color = colors.textMuted.copy(alpha = alpha),
          maxLines = valueMaxLines,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (end is RowEnd.PencilAndChevron) PencilThenChevron(end)
  }
}

@Composable
private fun RowScope.PencilThenChevron(end: RowEnd.PencilAndChevron) {
  val gap = GlorianaTheme.widthClass.gapPast(ButtonSize.XS.minHeight, GlorianaTheme.spacing.s12)
  Spacer(Modifier.width(gap))
  EditPencil(end.edits, end.onEdit, size = ButtonSize.XS.minHeight, kind = IconButtonKind.Tonal)
  Spacer(Modifier.width(gap))
  RowChevron()
}

@Composable
private fun RowChevron(modifier: Modifier = Modifier) {
  Icon(
    painterResource(Res.drawable.ic_chevron_right),
    null,
    modifier.size(ChevronSize),
    tint = GlorianaTheme.colors.textMuted,
  )
}
