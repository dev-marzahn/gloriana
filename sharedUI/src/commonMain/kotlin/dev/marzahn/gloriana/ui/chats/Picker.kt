package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.ui.components.DefaultMark
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RowTile
import dev.marzahn.gloriana.ui.components.highlighted
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.picker.PickerHeader
import dev.marzahn.gloriana.ui.picker.PickerMatch
import dev.marzahn.gloriana.ui.picker.PickerText
import dev.marzahn.gloriana.ui.picker.SearchablePickerList
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_check_20
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

private val PickerRowHeight = 64.dp

class PickerChoices(
  val kind: PickerKind,
  val items: List<PickerItem>,
  val currentId: Uuid?,
  val currentHeading: StringResource,
)

@Composable
fun ColumnScope.ChoicePicker(
  choices: PickerChoices,
  exit: PickerExit,
  onPick: (Uuid) -> Unit,
  onExit: () -> Unit,
  modifier: Modifier = Modifier,
  title: String = stringResource(choices.kind.title),
  subtitle: String? = null,
) {
  val kind = choices.kind
  PickerHeader(title, exit, onExit, subtitle = subtitle)
  val text = PickerText(search = kind.search, allHeading = kind.all, noMatch = kind.noMatch)
  val options = pickerOptions(choices.items, choices.currentId, choices.currentHeading)
  SearchablePickerList(options, text, modifier) { match, current ->
    val item = match.item
    PickerRow(
      PickerRowDisplay(item.name, item.line, item.showDefaultMark),
      match.inName,
      match.inLine,
      kind.icon,
      current,
    ) { onPick(item.id) }
  }
}

internal class PickerRowDisplay(
  val name: String,
  val line: String?,
  val showDefaultMark: Boolean = false,
)

@Composable
internal fun PickerRow(
  item: PickerRowDisplay,
  inName: IntRange?,
  inLine: IntRange?,
  icon: DrawableResource,
  current: Boolean,
  onClick: () -> Unit,
) {
  val colors = GlorianaTheme.colors
  val spacing = GlorianaTheme.spacing
  val type = GlorianaTheme.type.material
  val shape = GlorianaTheme.shapes.control
  Row(
    Modifier
      .fillMaxWidth()
      .tappable(shape, onClick = onClick)
      .background(if (current) colors.accentSoft else Color.Transparent, shape)
      .border(1.dp, if (current) colors.accentRing else Color.Transparent, shape)
      .heightIn(min = PickerRowHeight)
      .padding(horizontal = spacing.s8, vertical = spacing.s10),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
  ) {
    RowTile(icon, ListDensity.Screen)
    Column(Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.s6)) {
        Text(
          highlighted(item.name, inName),
          Modifier.weight(1f, fill = false),
          style = type.titleMedium,
          color = colors.text,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        DefaultMark(item.showDefaultMark)
      }
      val line = item.line
      if (!line.isNullOrEmpty()) {
        Text(
          highlighted(line, inLine),
          style = type.bodyMedium,
          color = colors.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (current) Icon(painterResource(Res.drawable.ic_check_20), null, tint = colors.accentText)
  }
}
